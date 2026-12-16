// Package docker는 Docker Engine API를 직접 호출한다 (외부 SDK 없이).
// Unix 소켓(/var/run/docker.sock) 또는 docker-socket-proxy 같은 tcp:// 주소를 쓸 수 있다.
package docker

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/url"
	"regexp"
	"sort"
	"strconv"
	"strings"
	"time"
)

const (
	LabelShow = "ember.show"
	LabelName = "ember.name"
)

// ErrNotFound는 ember.show 라벨이 붙은 컨테이너 중에 그 이름이 없을 때.
var ErrNotFound = errors.New("service not found")

// ErrForbidden은 docker-socket-proxy가 요청을 막았을 때 (POST=0 등).
var ErrForbidden = errors.New("docker API forbidden by proxy")

// Service는 위젯에 보여 줄 컨테이너 하나.
type Service struct {
	Name     string `json:"name"`
	State    string `json:"state"`            // running, exited, restarting, dead ...
	Health   string `json:"health,omitempty"` // healthy, unhealthy, starting
	ExitCode *int   `json:"exitCode,omitempty"`
}

// Detail은 GET /v1/services/{name} 응답에 쓰는 상세 정보.
type Detail struct {
	Service
	Image        string     `json:"image"`
	StartedAt    *time.Time `json:"startedAt,omitempty"`
	FinishedAt   *time.Time `json:"finishedAt,omitempty"`
	RestartCount int        `json:"restartCount"`
}

type Client struct {
	http *http.Client
	base string
}

// New는 주소에 맞는 클라이언트를 만든다.
// "tcp://host:port" 또는 "http://host:port"면 TCP로, 그 밖에는 Unix 소켓 경로로 본다.
func New(addr string) *Client {
	if strings.HasPrefix(addr, "tcp://") || strings.HasPrefix(addr, "http://") {
		base := "http://" + strings.TrimPrefix(strings.TrimPrefix(addr, "tcp://"), "http://")
		return &Client{http: &http.Client{}, base: strings.TrimRight(base, "/")}
	}
	tr := &http.Transport{
		DialContext: func(ctx context.Context, _, _ string) (net.Conn, error) {
			var d net.Dialer
			return d.DialContext(ctx, "unix", addr)
		},
	}
	return &Client{http: &http.Client{Transport: tr}, base: "http://docker"}
}

type container struct {
	ID     string            `json:"Id"`
	Names  []string          `json:"Names"`
	Labels map[string]string `json:"Labels"`
	State  string            `json:"State"`
	Status string            `json:"Status"`
}

func (ct container) displayName() string {
	if n := ct.Labels[LabelName]; n != "" {
		return n
	}
	if len(ct.Names) > 0 {
		return strings.TrimPrefix(ct.Names[0], "/")
	}
	return ct.ID
}

const (
	readTimeout    = 3 * time.Second
	restartTimeout = 30 * time.Second
)

// do는 요청을 보낸다. 타임아웃은 호출하는 쪽이 ctx로 건다 (다시 시작은 오래 걸린다).
func (c *Client) do(ctx context.Context, method, path string) (*http.Response, error) {
	req, err := http.NewRequestWithContext(ctx, method, c.base+path, nil)
	if err != nil {
		return nil, err
	}
	return c.http.Do(req)
}

func (c *Client) getJSON(ctx context.Context, path string, v any) error {
	ctx, cancel := context.WithTimeout(ctx, readTimeout)
	defer cancel()
	res, err := c.do(ctx, http.MethodGet, path)
	if err != nil {
		return err
	}
	defer res.Body.Close()
	if res.StatusCode == http.StatusNotFound {
		return ErrNotFound
	}
	if res.StatusCode != http.StatusOK {
		return fmt.Errorf("docker API %s: %s", path, res.Status)
	}
	return json.NewDecoder(res.Body).Decode(v)
}

func (c *Client) list(ctx context.Context) ([]container, error) {
	filters := fmt.Sprintf(`{"label":["%s=true"]}`, LabelShow)
	var cs []container
	err := c.getJSON(ctx, "/containers/json?all=true&filters="+url.QueryEscape(filters), &cs)
	return cs, err
}

// Services는 ember.show=true 라벨이 붙은 컨테이너를 이름순으로 돌려준다.
func (c *Client) Services(ctx context.Context) ([]Service, error) {
	cs, err := c.list(ctx)
	if err != nil {
		return nil, err
	}
	out := make([]Service, 0, len(cs))
	for _, ct := range cs {
		out = append(out, toService(ct))
	}
	sort.Slice(out, func(i, j int) bool { return out[i].Name < out[j].Name })
	return out, nil
}

// find는 표시 이름으로 컨테이너를 찾는다. ember.show 라벨이 없는 컨테이너는 찾지 않는다.
func (c *Client) find(ctx context.Context, name string) (container, error) {
	cs, err := c.list(ctx)
	if err != nil {
		return container{}, err
	}
	for _, ct := range cs {
		if ct.displayName() == name {
			return ct, nil
		}
	}
	return container{}, ErrNotFound
}

type inspect struct {
	RestartCount int `json:"RestartCount"`
	Config       struct {
		Image string `json:"Image"`
	} `json:"Config"`
	State struct {
		Status     string `json:"Status"`
		ExitCode   int    `json:"ExitCode"`
		StartedAt  string `json:"StartedAt"`
		FinishedAt string `json:"FinishedAt"`
		Health     *struct {
			Status string `json:"Status"`
		} `json:"Health"`
	} `json:"State"`
}

// Detail은 서비스 하나의 상세 정보를 돌려준다.
func (c *Client) Detail(ctx context.Context, name string) (Detail, error) {
	ct, err := c.find(ctx, name)
	if err != nil {
		return Detail{}, err
	}
	var in inspect
	if err := c.getJSON(ctx, "/containers/"+url.PathEscape(ct.ID)+"/json", &in); err != nil {
		return Detail{}, err
	}
	return toDetail(name, in), nil
}

func toDetail(name string, in inspect) Detail {
	d := Detail{
		Service:      Service{Name: name, State: in.State.Status},
		Image:        in.Config.Image,
		StartedAt:    parseDockerTime(in.State.StartedAt),
		RestartCount: in.RestartCount,
	}
	if in.State.Health != nil && in.State.Health.Status != "none" {
		d.Health = in.State.Health.Status
	}
	if d.State == "exited" || d.State == "dead" {
		code := in.State.ExitCode
		d.ExitCode = &code
		d.FinishedAt = parseDockerTime(in.State.FinishedAt)
	}
	return d
}

// Docker는 시작한 적 없는 시각을 "0001-01-01T00:00:00Z"로 준다.
func parseDockerTime(s string) *time.Time {
	t, err := time.Parse(time.RFC3339Nano, s)
	if err != nil || t.Year() <= 1 {
		return nil
	}
	t = t.UTC().Truncate(time.Second)
	return &t
}

// Restart는 서비스를 다시 시작한다. 컨테이너에 10초 동안 정상 종료할 시간을 준다.
func (c *Client) Restart(ctx context.Context, name string) error {
	ct, err := c.find(ctx, name)
	if err != nil {
		return err
	}
	ctx, cancel := context.WithTimeout(ctx, restartTimeout)
	defer cancel()
	res, err := c.do(ctx, http.MethodPost, "/containers/"+url.PathEscape(ct.ID)+"/restart?t=10")
	if err != nil {
		return err
	}
	defer res.Body.Close()
	if res.StatusCode == http.StatusForbidden {
		return ErrForbidden
	}
	if res.StatusCode != http.StatusNoContent {
		b, _ := io.ReadAll(io.LimitReader(res.Body, 512))
		return fmt.Errorf("docker restart: %s %s", res.Status, strings.TrimSpace(string(b)))
	}
	return nil
}

func toService(ct container) Service {
	s := Service{Name: ct.displayName(), State: ct.State, Health: parseHealth(ct.Status)}
	if ct.State == "exited" || ct.State == "dead" {
		s.ExitCode = parseExitCode(ct.Status)
	}
	return s
}

// "Up 2 hours (healthy)" / "Up 3 seconds (health: starting)"
func parseHealth(status string) string {
	switch {
	case strings.Contains(status, "(unhealthy)"):
		return "unhealthy"
	case strings.Contains(status, "(healthy)"):
		return "healthy"
	case strings.Contains(status, "(health: starting)"):
		return "starting"
	}
	return ""
}

var exitRe = regexp.MustCompile(`^Exited \((-?\d+)\)`)

// "Exited (1) 3 hours ago"
func parseExitCode(status string) *int {
	m := exitRe.FindStringSubmatch(status)
	if m == nil {
		return nil
	}
	n, err := strconv.Atoi(m[1])
	if err != nil {
		return nil
	}
	return &n
}
