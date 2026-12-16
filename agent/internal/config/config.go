// Package config는 환경 변수에서 ember-agent 설정을 읽는다.
package config

import (
	"errors"
	"os"
	"strings"
)

type Config struct {
	Addr         string          // EMBER_ADDR, 기본 ":8787"
	Token        string          // EMBER_TOKEN, 필수
	Host         string          // EMBER_HOST, 기본 os.Hostname()
	Restartable  map[string]bool // EMBER_RESTARTABLE, 쉼표로 구분한 서비스 이름
	ThermalDir   string          // EMBER_THERMAL_DIR, 기본 "/sys/class/thermal"
	ThermalZone  string          // EMBER_THERMAL_ZONE, 사용할 thermal zone의 type (비우면 자동 선택)
	ProcDir      string          // EMBER_PROC_DIR, 기본 "/proc"
	DockerSocket string          // EMBER_DOCKER_SOCKET, 기본 "/var/run/docker.sock". "tcp://host:port"면 docker-socket-proxy 등으로 TCP 연결
}

func Load() (Config, error) {
	c := Config{
		Addr:         env("EMBER_ADDR", ":8787"),
		Token:        os.Getenv("EMBER_TOKEN"),
		Host:         os.Getenv("EMBER_HOST"),
		Restartable:  parseList(os.Getenv("EMBER_RESTARTABLE")),
		ThermalDir:   env("EMBER_THERMAL_DIR", "/sys/class/thermal"),
		ThermalZone:  os.Getenv("EMBER_THERMAL_ZONE"),
		ProcDir:      env("EMBER_PROC_DIR", "/proc"),
		DockerSocket: env("EMBER_DOCKER_SOCKET", "/var/run/docker.sock"),
	}
	if c.Token == "" {
		return c, errors.New("EMBER_TOKEN이 비어 있습니다")
	}
	if c.Host == "" {
		h, _ := os.Hostname()
		c.Host = h
	}
	return c, nil
}

func env(key, def string) string {
	if v := os.Getenv(key); v != "" {
		return v
	}
	return def
}

func parseList(s string) map[string]bool {
	m := map[string]bool{}
	for _, p := range strings.Split(s, ",") {
		if p = strings.TrimSpace(p); p != "" {
			m[p] = true
		}
	}
	return m
}
