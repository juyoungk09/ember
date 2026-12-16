package main

import (
	"context"
	"errors"
	"flag"
	"log/slog"
	"net/http"
	"os"
	"os/signal"
	"syscall"
	"time"

	"ember/agent/internal/api"
	"ember/agent/internal/config"
	"ember/agent/internal/docker"
	"ember/agent/internal/metrics"
)

func main() {
	healthcheck := flag.Bool("healthcheck", false, "로컬 /healthz를 확인하고 종료 (컨테이너 HEALTHCHECK용)")
	flag.Parse()

	log := slog.New(slog.NewJSONHandler(os.Stdout, nil))

	if *healthcheck {
		os.Exit(runHealthcheck())
	}

	cfg, err := config.Load()
	if err != nil {
		log.Error("설정 오류", "err", err)
		os.Exit(1)
	}

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	cpu := metrics.NewCPUSampler(cfg.ProcDir, time.Second)
	go cpu.Run(ctx)

	history := metrics.NewHistory()
	rec := &metrics.Recorder{History: history, CPU: cpu, ThermalDir: cfg.ThermalDir, ThermalZone: cfg.ThermalZone}
	go rec.Run(ctx.Done())

	if len(cfg.Restartable) == 0 {
		log.Info("다시 시작 기능 꺼짐 (EMBER_RESTARTABLE 비어 있음)")
	}

	srv := &http.Server{
		Addr: cfg.Addr,
		Handler: api.New(cfg, api.Deps{
			CPU:     cpu,
			History: history,
			Docker:  docker.New(cfg.DockerSocket),
			Log:     log,
		}).Handler(),
		ReadHeaderTimeout: 5 * time.Second,
		WriteTimeout:      40 * time.Second, // 다시 시작은 최대 30초 걸린다
	}

	go func() {
		<-ctx.Done()
		shutdownCtx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
		defer cancel()
		srv.Shutdown(shutdownCtx)
	}()

	log.Info("ember-agent 시작", "addr", cfg.Addr, "host", cfg.Host)
	if err := srv.ListenAndServe(); err != nil && !errors.Is(err, http.ErrServerClosed) {
		log.Error("서버 오류", "err", err)
		os.Exit(1)
	}
}

func runHealthcheck() int {
	addr := os.Getenv("EMBER_ADDR")
	if addr == "" {
		addr = ":8787"
	}
	if addr[0] == ':' {
		addr = "127.0.0.1" + addr
	}
	c := http.Client{Timeout: 2 * time.Second}
	res, err := c.Get("http://" + addr + "/healthz")
	if err != nil || res.StatusCode != http.StatusOK {
		return 1
	}
	return 0
}
