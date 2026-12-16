package api

import (
	"encoding/json"
	"io"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"sync/atomic"
	"testing"
	"time"

	"ember/agent/internal/config"
	"ember/agent/internal/docker"
	"ember/agent/internal/metrics"
)

// fakeDocker는 Docker Engine API 중 ember-agent가 쓰는 부분만 흉내 낸다.
type fakeDocker struct {
	restarts atomic.Int32
}

func (f *fakeDocker) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	switch {
	case r.Method == "GET" && r.URL.Path == "/containers/json":
		io.WriteString(w, `[
		  {"Id":"c1","Names":["/portfolio-1"],"Labels":{"ember.show":"true","ember.name":"portfolio"},"State":"running","Status":"Up 2 hours (healthy)"},
		  {"Id":"c2","Names":["/bot"],"Labels":{"ember.show":"true"},"State":"exited","Status":"Exited (1) 3 hours ago"}
		]`)
	case r.Method == "GET" && r.URL.Path == "/containers/c2/json":
		io.WriteString(w, `{"RestartCount":4,"Config":{"Image":"bot:latest"},
		  "State":{"Status":"exited","ExitCode":1,"StartedAt":"2026-12-16T01:00:00.123Z","FinishedAt":"2026-12-16T02:00:00Z"}}`)
	case r.Method == "POST" && r.URL.Path == "/containers/c2/restart":
		f.restarts.Add(1)
		w.WriteHeader(http.StatusNoContent)
	default:
		http.NotFound(w, r)
	}
}

type env struct {
	ts     *httptest.Server
	docker *fakeDocker
	now    *time.Time
	hist   *metrics.History
}

func newEnv(t *testing.T, withDocker bool) *env {
	t.Helper()
	proc := t.TempDir()
	os.WriteFile(filepath.Join(proc, "loadavg"), []byte("0.82 0.71 0.65 1/100 42\n"), 0o644)

	e := &env{docker: &fakeDocker{}, hist: metrics.NewHistory()}
	now := time.Date(2026, 12, 16, 3, 0, 0, 0, time.UTC)
	e.now = &now

	sock := filepath.Join(proc, "no.sock")
	if withDocker {
		d := httptest.NewServer(e.docker)
		t.Cleanup(d.Close)
		sock = "tcp://" + strings.TrimPrefix(d.URL, "http://")
	}
	cfg := config.Config{
		Token:       "secret",
		Host:        "rock5t",
		ProcDir:     proc,
		ThermalDir:  filepath.Join(proc, "no-thermal"),
		Restartable: map[string]bool{"bot": true},
	}
	s := New(cfg, Deps{
		CPU:     metrics.NewCPUSampler(proc, time.Second),
		History: e.hist,
		Docker:  docker.New(sock),
		Log:     slog.New(slog.NewTextHandler(io.Discard, nil)),
		Now:     func() time.Time { return *e.now },
	})
	e.ts = httptest.NewServer(s.Handler())
	t.Cleanup(e.ts.Close)
	return e
}

func (e *env) req(t *testing.T, method, path string) (*http.Response, map[string]json.RawMessage) {
	t.Helper()
	req, _ := http.NewRequest(method, e.ts.URL+path, nil)
	req.Header.Set("Authorization", "Bearer secret")
	res, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	defer res.Body.Close()
	var body map[string]json.RawMessage
	json.NewDecoder(res.Body).Decode(&body)
	return res, body
}

func TestHealthzNoAuth(t *testing.T) {
	e := newEnv(t, false)
	res, err := http.Get(e.ts.URL + "/healthz")
	if err != nil || res.StatusCode != 200 {
		t.Fatalf("healthz: %v %v", res, err)
	}
}

func TestRequiresToken(t *testing.T) {
	e := newEnv(t, false)
	for _, p := range []string{"/v1/status", "/v1/history?metric=temp", "/v1/services/bot"} {
		res, _ := http.Get(e.ts.URL + p)
		if res.StatusCode != http.StatusUnauthorized {
			t.Fatalf("%s: got %d", p, res.StatusCode)
		}
	}
}

func TestStatusWithoutDocker(t *testing.T) {
	e := newEnv(t, false)
	res, body := e.req(t, "GET", "/v1/status")
	if res.StatusCode != 200 {
		t.Fatalf("status %d", res.StatusCode)
	}
	var cpu CPU
	json.Unmarshal(body["cpu"], &cpu)
	if cpu.Load[0] != 0.82 || cpu.TempC != nil {
		t.Fatalf("cpu %+v", cpu)
	}
	// 온도·도커를 못 읽으면 null (명세서 7장)
	if string(body["services"]) != "null" {
		t.Fatalf("services = %s", body["services"])
	}
}

func TestStatusWithDocker(t *testing.T) {
	e := newEnv(t, true)
	_, body := e.req(t, "GET", "/v1/status")
	var svcs []docker.Service
	json.Unmarshal(body["services"], &svcs)
	if len(svcs) != 2 || svcs[0].Name != "bot" || svcs[1].Name != "portfolio" || svcs[1].Health != "healthy" {
		t.Fatalf("services %+v", svcs)
	}
}

func TestHistory(t *testing.T) {
	e := newEnv(t, false)
	for i := 89; i >= 0; i-- { // 오래된 것부터
		e.hist.Add(metrics.MetricTemp, e.now.Add(-time.Duration(i)*time.Minute), 60)
	}
	res, body := e.req(t, "GET", "/v1/history?metric=temp&minutes=30")
	if res.StatusCode != 200 || string(body["step"]) != "60" {
		t.Fatalf("history %d %s", res.StatusCode, body["step"])
	}
	var pts [][2]float64
	json.Unmarshal(body["points"], &pts)
	if len(pts) != 31 { // -30분 ~ 지금 (양 끝 포함)
		t.Fatalf("got %d points", len(pts))
	}

	res, body = e.req(t, "GET", "/v1/history?metric=usage")
	if res.StatusCode != 200 || string(body["points"]) != "[]" {
		t.Fatalf("empty usage: %s", body["points"])
	}
	for _, q := range []string{"metric=cpu", "metric=temp&minutes=0", "metric=temp&minutes=2000"} {
		if res, _ := e.req(t, "GET", "/v1/history?"+q); res.StatusCode != 400 {
			t.Fatalf("%s: got %d", q, res.StatusCode)
		}
	}
}

func TestServiceDetail(t *testing.T) {
	e := newEnv(t, true)
	res, body := e.req(t, "GET", "/v1/services/bot")
	if res.StatusCode != 200 {
		t.Fatalf("got %d", res.StatusCode)
	}
	var d ServiceDetail
	b, _ := json.Marshal(body)
	json.Unmarshal(b, &d)
	if d.Image != "bot:latest" || d.RestartCount != 4 || d.ExitCode == nil || *d.ExitCode != 1 || !d.Restartable {
		t.Fatalf("detail %+v", d)
	}
	if d.StartedAt == nil || d.StartedAt.Format(time.RFC3339) != "2026-12-16T01:00:00Z" {
		t.Fatalf("startedAt %v", d.StartedAt)
	}

	if res, _ := e.req(t, "GET", "/v1/services/nope"); res.StatusCode != 404 {
		t.Fatalf("missing: got %d", res.StatusCode)
	}
	if res, _ := newEnv(t, false).req(t, "GET", "/v1/services/bot"); res.StatusCode != 503 {
		t.Fatalf("no docker: got %d", res.StatusCode)
	}
}

func TestRestart(t *testing.T) {
	e := newEnv(t, true)

	if res, _ := e.req(t, "POST", "/v1/services/portfolio/restart"); res.StatusCode != 403 {
		t.Fatalf("not allowed: got %d", res.StatusCode)
	}
	if res, _ := e.req(t, "POST", "/v1/services/bot/restart"); res.StatusCode != 200 {
		t.Fatalf("restart: got %d", res.StatusCode)
	}
	res, _ := e.req(t, "POST", "/v1/services/bot/restart")
	if res.StatusCode != 429 || res.Header.Get("Retry-After") == "" {
		t.Fatalf("rate limit: got %d", res.StatusCode)
	}
	*e.now = e.now.Add(61 * time.Second)
	if res, _ := e.req(t, "POST", "/v1/services/bot/restart"); res.StatusCode != 200 {
		t.Fatalf("after a minute: got %d", res.StatusCode)
	}
	if n := e.docker.restarts.Load(); n != 2 {
		t.Fatalf("docker restarts = %d", n)
	}
}
