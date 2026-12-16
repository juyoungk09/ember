package docker

import "testing"

func TestToService(t *testing.T) {
	s := toService(container{
		Names:  []string{"/bot-1"},
		Labels: map[string]string{LabelName: "bot"},
		State:  "exited",
		Status: "Exited (1) 3 hours ago",
	})
	if s.Name != "bot" || s.State != "exited" || s.ExitCode == nil || *s.ExitCode != 1 {
		t.Fatalf("got %+v", s)
	}

	s = toService(container{Names: []string{"/portfolio"}, State: "running", Status: "Up 2 hours (healthy)"})
	if s.Name != "portfolio" || s.Health != "healthy" || s.ExitCode != nil {
		t.Fatalf("got %+v", s)
	}

	if h := parseHealth("Up 1 minute (unhealthy)"); h != "unhealthy" {
		t.Fatalf("got %q", h)
	}
}
