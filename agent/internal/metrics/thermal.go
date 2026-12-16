package metrics

import (
	"os"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
)

// CPUTemp는 CPU 온도(°C)를 돌려준다. 읽지 못하면 nil.
//
// zoneType이 있으면 type이 정확히 같은 zone을 쓰고, 없으면
// "cpu"가 들어간 zone → "soc"가 들어간 zone → thermal_zone0 순으로 고른다.
// TODO: Rock 5T(RK3588)에서 실제 type 이름을 확인하고 기본값을 정한다.
func CPUTemp(thermalDir, zoneType string) *float64 {
	zones, _ := filepath.Glob(filepath.Join(thermalDir, "thermal_zone*"))
	sort.Strings(zones)
	if len(zones) == 0 {
		return nil
	}

	pick := ""
	types := map[string]string{}
	for _, z := range zones {
		b, err := os.ReadFile(filepath.Join(z, "type"))
		if err != nil {
			continue
		}
		types[z] = strings.ToLower(strings.TrimSpace(string(b)))
	}
	if zoneType != "" {
		for _, z := range zones {
			if types[z] == strings.ToLower(zoneType) {
				pick = z
				break
			}
		}
	} else {
		for _, key := range []string{"cpu", "soc"} {
			for _, z := range zones {
				if strings.Contains(types[z], key) {
					pick = z
					break
				}
			}
			if pick != "" {
				break
			}
		}
		if pick == "" {
			pick = zones[0]
		}
	}
	if pick == "" {
		return nil
	}

	b, err := os.ReadFile(filepath.Join(pick, "temp"))
	if err != nil {
		return nil
	}
	milli, err := strconv.ParseFloat(strings.TrimSpace(string(b)), 64)
	if err != nil {
		return nil
	}
	t := float64(int(milli/100)) / 10 // 소수 첫째 자리까지
	return &t
}
