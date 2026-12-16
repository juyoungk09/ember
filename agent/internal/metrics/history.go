package metrics

import (
	"encoding/json"
	"sync"
	"time"
)

const (
	MetricTemp  = "temp"
	MetricUsage = "usage"

	// HistoryStep은 기록 간격, HistoryMax는 메모리에 남기는 개수 (24시간).
	HistoryStep = time.Minute
	HistoryMax  = 24 * 60
)

// Point는 JSON에서 [유닉스 초, 값]으로 나간다 (명세서 5.2).
type Point struct {
	T int64
	V float64
}

func (p Point) MarshalJSON() ([]byte, error) {
	return json.Marshal([2]any{p.T, p.V})
}

// History는 지표별로 최근 24시간 값을 메모리에 보관한다. 재시작하면 비워진다.
type History struct {
	mu     sync.RWMutex
	series map[string][]Point
}

func NewHistory() *History {
	return &History{series: map[string][]Point{}}
}

func (h *History) Add(metric string, t time.Time, v float64) {
	h.mu.Lock()
	defer h.mu.Unlock()
	s := h.series[metric]
	p := Point{T: t.Unix(), V: v}
	if n := len(s); n > 0 && s[n-1].T >= p.T { // 같은 분에 두 번 기록되면 덮어쓴다
		s[n-1] = p
		return
	}
	s = append(s, p)
	if len(s) > HistoryMax {
		s = append([]Point(nil), s[len(s)-HistoryMax:]...)
	}
	h.series[metric] = s
}

// Since는 since 이후의 값을 오래된 것부터 돌려준다. 없으면 빈 슬라이스.
func (h *History) Since(metric string, since time.Time) []Point {
	h.mu.RLock()
	defer h.mu.RUnlock()
	s := h.series[metric]
	cut := since.Unix()
	i := len(s)
	for i > 0 && s[i-1].T >= cut {
		i--
	}
	return append([]Point{}, s[i:]...)
}

// Recorder는 1분마다 온도와 CPU 사용률을 History에 넣는다.
type Recorder struct {
	History     *History
	CPU         *CPUSampler
	ThermalDir  string
	ThermalZone string
}

func (r *Recorder) record(now time.Time) {
	t := now.Truncate(HistoryStep)
	if temp := CPUTemp(r.ThermalDir, r.ThermalZone); temp != nil {
		r.History.Add(MetricTemp, t, *temp)
	}
	r.History.Add(MetricUsage, t, r.CPU.Usage())
}

// Run은 다음 정각 분에 맞춰 1분마다 기록한다. 첫 사용률 값이 나오도록 처음 한 번은 몇 초 뒤에 기록한다.
func (r *Recorder) Run(done <-chan struct{}) {
	select {
	case <-done:
		return
	case <-time.After(3 * time.Second):
		r.record(time.Now())
	}
	for {
		next := time.Now().Truncate(HistoryStep).Add(HistoryStep)
		select {
		case <-done:
			return
		case <-time.After(time.Until(next)):
			r.record(time.Now())
		}
	}
}
