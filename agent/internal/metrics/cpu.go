package metrics

import (
	"bufio"
	"context"
	"errors"
	"math"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"time"
)

type cpuTimes struct{ idle, total uint64 }

// CPUSampler는 /proc/stat을 주기적으로 읽어 CPU 사용률(0~1)을 계산한다.
type CPUSampler struct {
	procDir  string
	interval time.Duration

	mu    sync.RWMutex
	usage float64
}

func NewCPUSampler(procDir string, interval time.Duration) *CPUSampler {
	return &CPUSampler{procDir: procDir, interval: interval}
}

// Usage는 마지막으로 계산한 사용률을 돌려준다.
func (s *CPUSampler) Usage() float64 {
	s.mu.RLock()
	defer s.mu.RUnlock()
	return s.usage
}

// Run은 ctx가 끝날 때까지 사용률을 갱신한다.
func (s *CPUSampler) Run(ctx context.Context) {
	prev, _ := readCPUTimes(s.procDir)
	t := time.NewTicker(s.interval)
	defer t.Stop()
	for {
		select {
		case <-ctx.Done():
			return
		case <-t.C:
			cur, err := readCPUTimes(s.procDir)
			if err != nil {
				continue
			}
			u := usageBetween(prev, cur)
			prev = cur
			s.mu.Lock()
			s.usage = u
			s.mu.Unlock()
		}
	}
}

func usageBetween(a, b cpuTimes) float64 {
	dt := float64(b.total - a.total)
	if b.total <= a.total || dt == 0 {
		return 0
	}
	u := 1 - float64(b.idle-a.idle)/dt
	return math.Round(math.Max(0, math.Min(1, u))*100) / 100
}

func readCPUTimes(procDir string) (cpuTimes, error) {
	f, err := os.Open(filepath.Join(procDir, "stat"))
	if err != nil {
		return cpuTimes{}, err
	}
	defer f.Close()
	sc := bufio.NewScanner(f)
	if !sc.Scan() {
		return cpuTimes{}, errors.New("/proc/stat이 비어 있습니다")
	}
	return parseCPULine(sc.Text())
}

// parseCPULine은 "cpu  user nice system idle iowait irq softirq steal ..." 줄을 읽는다.
func parseCPULine(line string) (cpuTimes, error) {
	f := strings.Fields(line)
	if len(f) < 5 || f[0] != "cpu" {
		return cpuTimes{}, errors.New("cpu 줄 형식이 이상합니다")
	}
	var c cpuTimes
	for i, v := range f[1:] {
		if i >= 8 { // guest, guest_nice는 user에 이미 포함된다
			break
		}
		n, err := strconv.ParseUint(v, 10, 64)
		if err != nil {
			return cpuTimes{}, err
		}
		c.total += n
		if i == 3 || i == 4 { // idle, iowait
			c.idle += n
		}
	}
	return c, nil
}
