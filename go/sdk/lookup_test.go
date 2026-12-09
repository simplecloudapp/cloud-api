package simplecloud

import (
	"context"
	"net/http"
	"net/http/httptest"
	"sync/atomic"
	"testing"
)

func TestGetByNameRetriesWhenTheGroupIsNotListedYet(t *testing.T) {
	var calls atomic.Int32
	server := httptest.NewServer(http.HandlerFunc(func(writer http.ResponseWriter, _ *http.Request) {
		writer.Header().Set("Content-Type", "application/json")
		if calls.Add(1) == 1 {
			_, _ = writer.Write([]byte(`{"count":0,"server_groups":[]}`))
			return
		}
		_, _ = writer.Write([]byte(`{"count":1,"server_groups":[{"server_group_id":"group-1","name":"lobby"}]}`))
	}))
	defer server.Close()

	client := newTestClient(t, server.URL)
	group, _, err := client.Groups.GetByName(context.Background(), "lobby")
	if err != nil {
		t.Fatal(err)
	}
	if group.GetServerGroupId() != "group-1" || calls.Load() != 2 {
		t.Fatalf("group = %q after %d calls", group.GetServerGroupId(), calls.Load())
	}
}
