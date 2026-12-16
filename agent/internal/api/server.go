// Package api는 ember-agent의 HTTP API (명세서 5장)를 구현한다.
package api

import (
	"context"
	"crypto/subtle"
	"encoding/json"
	"errors"
	"log/slog"
	"net/http"
	"strconv"
	"strings"
	"sync"
	"time"

	"ember/agent/internal/config"
	"ember/agent/internal/docker"
	"ember/agent/internal/metrics"
)

const (
	cacheTTL        = 5 * time.Second
	restartInterval = time.Minute
)

type CPU struct {
	TempC *float64   `json:"tempC"`
	Usage float64    `json:"usage"`
	Load  [3]float64 `json:"load"`
}

type Status struct {
	Host     string           `json:"host"`
	Time     time.Time        `json:"time"`
	CPU      CPU              `json:"cpu"`
	Services []docker.Service `json:"services"` // Docker를 읽지 못하면 null
}

type History struct {
	Metric string          `json:"metric"`
	Step   int             `json:"step"`
	Points []metrics.Point `json:"points"`
}

type ServiceDetail struct {
	docker.Detail
	Restartable bool `json:"restartable"`
}

type Deps struct {
	CPU     *metrics.CPUSampler
	History *metrics.History
	Docker  *docker.Client
	Log     *slog.Logger
	Now     func() time.Time // 테스트용. nil이면 time.Now
}

type Server struct {
	cfg  config.Config
	deps Deps

	mu       sync.Mutex
	cached   *Status
	cachedAt time.Time

	restartMu   sync.Mutex
	lastRestart map[string]time.Time
}

func New(cfg config.Config, deps Deps) *Server {
	if deps.Now == nil {
		deps.Now = time.Now
	}
	return &Server{cfg: cfg, deps: deps, lastRestart: map[string]time.Time{}}
}

func (s *Server) Handler() http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, _ *http.Request) {
		w.WriteHeader(http.StatusOK)
		w.Write([]byte("ok"))
	})

	v1 := http.NewServeMux()
	v1.HandleFunc("GET /v1/status", s.handleStatus)
	v1.HandleFunc("GET /v1/history", s.handleHistory)
	v1.HandleFunc("GET /v1/services/{name}", s.handleService)
	v1.HandleFunc("POST /v1/services/{name}/restart", s.handleRestart)
	mux.Handle("/v1/", s.auth(v1))

	return s.logRequests(mux)
}

func (s *Server) handleStatus(w http.ResponseWriter, r *http.Request) {
	writeJSON(w, http.StatusOK, s.status(r.Context()))
}

// status는 5초 동안 캐시한 요약을 돌려준다.
func (s *Server) status(ctx context.Context) *Status {
	s.mu.Lock()
	defer s.mu.Unlock()
	now := s.deps.Now()
	if s.cached != nil && now.Sub(s.cachedAt) < cacheTTL {
		return s.cached
	}

	st := &Status{
		Host: s.cfg.Host,
		Time: now.UTC().Truncate(time.Second),
		CPU: CPU{
			TempC: metrics.CPUTemp(s.cfg.ThermalDir, s.cfg.ThermalZone),
			Usage: s.deps.CPU.Usage(),
		},
	}
	if load, err := metrics.LoadAvg(s.cfg.ProcDir); err == nil {
		st.CPU.Load = load
	} else {
		s.deps.Log.Warn("loadavg 읽기 실패", "err", err)
	}
	if svcs, err := s.deps.Docker.Services(ctx); err == nil {
		st.Services = svcs
	} else {
		s.deps.Log.Warn("docker 목록 읽기 실패", "err", err)
	}

	s.cached, s.cachedAt = st, now
	return st
}

func (s *Server) invalidateStatus() {
	s.mu.Lock()
	s.cached = nil
	s.mu.Unlock()
}

// GET /v1/history?metric=temp|usage&minutes=60
func (s *Server) handleHistory(w http.ResponseWriter, r *http.Request) {
	metric := r.URL.Query().Get("metric")
	if metric != metrics.MetricTemp && metric != metrics.MetricUsage {
		writeError(w, http.StatusBadRequest, "metric은 temp 또는 usage")
		return
	}
	minutes := 60
	if v := r.URL.Query().Get("minutes"); v != "" {
		n, err := strconv.Atoi(v)
		if err != nil || n < 1 || n > metrics.HistoryMax {
			writeError(w, http.StatusBadRequest, "minutes는 1~1440")
			return
		}
		minutes = n
	}
	since := s.deps.Now().Add(-time.Duration(minutes) * time.Minute)
	writeJSON(w, http.StatusOK, History{
		Metric: metric,
		Step:   int(metrics.HistoryStep / time.Second),
		Points: s.deps.History.Since(metric, since),
	})
}

// GET /v1/services/{name}
func (s *Server) handleService(w http.ResponseWriter, r *http.Request) {
	name := r.PathValue("name")
	d, err := s.deps.Docker.Detail(r.Context(), name)
	switch {
	case errors.Is(err, docker.ErrNotFound):
		writeError(w, http.StatusNotFound, "service not found")
	case err != nil:
		s.deps.Log.Warn("docker 상세 읽기 실패", "name", name, "err", err)
		writeError(w, http.StatusServiceUnavailable, "docker unavailable")
	default:
		writeJSON(w, http.StatusOK, ServiceDetail{Detail: d, Restartable: s.cfg.Restartable[name]})
	}
}

// POST /v1/services/{name}/restart
// 허용 목록(EMBER_RESTARTABLE)에 있는 서비스만, 서비스마다 1분에 한 번.
func (s *Server) handleRestart(w http.ResponseWriter, r *http.Request) {
	name := r.PathValue("name")
	if !s.cfg.Restartable[name] {
		writeError(w, http.StatusForbidden, "restart not allowed")
		return
	}

	s.restartMu.Lock()
	now := s.deps.Now()
	if last, ok := s.lastRestart[name]; ok && now.Sub(last) < restartInterval {
		s.restartMu.Unlock()
		retry := int((restartInterval - now.Sub(last)).Seconds()) + 1
		w.Header().Set("Retry-After", strconv.Itoa(retry))
		writeError(w, http.StatusTooManyRequests, "1분에 한 번만 다시 시작할 수 있습니다")
		return
	}
	s.lastRestart[name] = now // 실패해도 기록해서 연달아 누르는 것을 막는다
	s.restartMu.Unlock()

	err := s.deps.Docker.Restart(r.Context(), name)
	switch {
	case errors.Is(err, docker.ErrForbidden):
		writeError(w, http.StatusForbidden, "docker-socket-proxy가 다시 시작을 막고 있습니다 (EMBER_DOCKER_POST=1 필요)")
	case errors.Is(err, docker.ErrNotFound):
		writeError(w, http.StatusNotFound, "service not found")
	case err != nil:
		s.deps.Log.Error("다시 시작 실패", "name", name, "err", err)
		writeError(w, http.StatusInternalServerError, err.Error())
	default:
		s.deps.Log.Info("다시 시작", "name", name)
		s.invalidateStatus()
		writeJSON(w, http.StatusOK, map[string]any{"name": name, "restarted": true})
	}
}

func (s *Server) auth(next http.Handler) http.Handler {
	want := []byte("Bearer " + s.cfg.Token)
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		got := []byte(r.Header.Get("Authorization"))
		if subtle.ConstantTimeCompare(got, want) != 1 {
			writeError(w, http.StatusUnauthorized, "unauthorized")
			return
		}
		next.ServeHTTP(w, r)
	})
}

func (s *Server) logRequests(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		start := time.Now()
		next.ServeHTTP(w, r)
		if !strings.HasPrefix(r.URL.Path, "/healthz") {
			s.deps.Log.Info("req", "method", r.Method, "path", r.URL.Path, "dur", time.Since(start))
		}
	})
}

func writeJSON(w http.ResponseWriter, code int, v any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(code)
	json.NewEncoder(w).Encode(v)
}

func writeError(w http.ResponseWriter, code int, msg string) {
	writeJSON(w, code, map[string]string{"error": msg})
}
