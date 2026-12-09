package simplecloud

import "testing"

func TestServerNameFallsBackLikeTheJavaRuntime(t *testing.T) {
	tests := map[string]Runtime{
		"lobby-2":  {ServerID: "id-1", GroupName: "lobby", NumericalID: 2},
		"survival": {ServerID: "id-2", GroupName: "survival", NumericalID: -1},
		"id-3":     {ServerID: "id-3", NumericalID: -1},
	}
	for want, runtime := range tests {
		if got := runtime.ServerName(); got != want {
			t.Errorf("ServerName() = %q, want %q", got, want)
		}
	}
}

func TestCurrentRuntimeIgnoresAnInvalidNumericalID(t *testing.T) {
	t.Setenv("SIMPLECLOUD_GROUP", "lobby")
	t.Setenv("SIMPLECLOUD_NUMERICAL_ID", "abc")

	if got := CurrentRuntime().ServerName(); got != "lobby" {
		t.Fatalf("ServerName() = %q, want lobby", got)
	}
}
