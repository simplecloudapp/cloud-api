package simplecloud

import (
	"context"
	"net/http"
	"net/http/httptest"
	"testing"
)

func TestOnlineCountInGroupSumsPlayersOfTheGroupServers(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(writer http.ResponseWriter, request *http.Request) {
		if request.URL.Query().Get("name") != "lobby" {
			t.Errorf("name = %q, want lobby", request.URL.Query().Get("name"))
		}
		writer.Header().Set("Content-Type", "application/json")
		_, _ = writer.Write([]byte(`{"count":2,"servers":[{"player_count":3},{"player_count":4}]}`))
	}))
	defer server.Close()

	client := newTestClient(t, server.URL)
	count, _, err := client.Players.OnlineCountInGroup(context.Background(), "lobby")
	if err != nil {
		t.Fatal(err)
	}
	if count != 7 {
		t.Fatalf("count = %d, want 7", count)
	}
}
