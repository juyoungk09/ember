package metrics

import (
	"os"
	"path/filepath"
	"testing"
)

func TestParseLoadAvg(t *testing.T) {
	got, err := parseLoadAvg("0.82 0.71 0.65 2/345 6789\n")
	if err != nil {
		t.Fatal(err)
	}
	if got != [3]float64{0.82, 0.71, 0.65} {
		t.Fatalf("got %v", got)
	}
}

func TestUsageBetween(t *testing.T) {
	a, _ := parseCPULine("cpu  100 0 100 800 0 0 0 0 0 0")
	b, _ := parseCPULine("cpu  200 0 200 1400 0 0 0 0 0 0")
	// total +800, idle +600 → 25%
	if u := usageBetween(a, b); u != 0.25 {
		t.Fatalf("got %v", u)
	}
}

func TestCPUTempPicksCPUZone(t *testing.T) {
	dir := t.TempDir()
	write := func(zone, typ, temp string) {
		p := filepath.Join(dir, zone)
		os.MkdirAll(p, 0o755)
		os.WriteFile(filepath.Join(p, "type"), []byte(typ+"\n"), 0o644)
		os.WriteFile(filepath.Join(p, "temp"), []byte(temp+"\n"), 0o644)
	}
	write("thermal_zone0", "gpu-thermal", "45000")
	write("thermal_zone1", "bigcore0-cpu-thermal", "62437")

	got := CPUTemp(dir, "")
	if got == nil || *got != 62.4 {
		t.Fatalf("got %v", got)
	}
	if got := CPUTemp(dir, "gpu-thermal"); got == nil || *got != 45 {
		t.Fatalf("override: got %v", got)
	}
	if got := CPUTemp(filepath.Join(dir, "none"), ""); got != nil {
		t.Fatalf("missing dir: got %v", *got)
	}
}
