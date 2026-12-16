package metrics

import (
	"encoding/json"
	"testing"
	"time"
)

func TestHistorySinceAndCap(t *testing.T) {
	h := NewHistory()
	base := time.Unix(1_700_000_000, 0).Truncate(time.Minute)
	for i := 0; i < HistoryMax+10; i++ {
		h.Add(MetricTemp, base.Add(time.Duration(i)*time.Minute), float64(i))
	}
	all := h.Since(MetricTemp, base)
	if len(all) != HistoryMax || all[0].V != 10 {
		t.Fatalf("len=%d first=%v", len(all), all[0])
	}
	last := base.Add(time.Duration(HistoryMax+9) * time.Minute)
	got := h.Since(MetricTemp, last.Add(-2*time.Minute))
	if len(got) != 3 {
		t.Fatalf("got %d points", len(got))
	}
	if empty := h.Since(MetricUsage, base); empty == nil || len(empty) != 0 {
		t.Fatalf("empty series = %#v", empty)
	}
}

func TestHistorySameMinuteOverwrites(t *testing.T) {
	h := NewHistory()
	m := time.Unix(1_700_000_040, 0)
	h.Add(MetricUsage, m, 0.1)
	h.Add(MetricUsage, m, 0.2)
	got := h.Since(MetricUsage, m.Add(-time.Hour))
	if len(got) != 1 || got[0].V != 0.2 {
		t.Fatalf("got %v", got)
	}
}

func TestPointJSON(t *testing.T) {
	b, _ := json.Marshal([]Point{{T: 1765854000, V: 61.9}})
	if string(b) != "[[1765854000,61.9]]" {
		t.Fatalf("got %s", b)
	}
}
