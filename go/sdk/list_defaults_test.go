package simplecloud

import (
	"context"
	"net/http"
	"net/http/httptest"
	"testing"
)

func TestListsSendOnlyParametersTheCallerSet(t *testing.T) {
	var rawQuery string
	server := httptest.NewServer(http.HandlerFunc(func(writer http.ResponseWriter, request *http.Request) {
		rawQuery = request.URL.RawQuery
		writer.Header().Set("Content-Type", "application/json")
		_, _ = writer.Write([]byte(`{}`))
	}))
	defer server.Close()
	client := newTestClient(t, server.URL)
	ctx := context.Background()
	limit, offset := int32(5), int32(0)

	tests := []struct {
		name string
		list func() error
		want string
	}{
		{"groups", func() error {
			_, _, err := client.Groups.List(ctx, nil)
			return err
		}, ""},
		{"servers", func() error {
			_, _, err := client.Servers.List(ctx, nil)
			return err
		}, ""},
		{"persistent servers", func() error {
			_, _, err := client.PersistentServers.List(ctx, nil)
			return err
		}, ""},
		{"players", func() error {
			_, _, err := client.Players.List(ctx, nil)
			return err
		}, ""},
		{"audit events", func() error {
			_, _, err := client.Raw.AuditAPI.ListAuditEvents(ctx).XNetworkID("network-1").Execute()
			return err
		}, ""},
		{"groups with offset 0", func() error {
			_, _, err := client.Groups.List(ctx, &GroupQuery{Limit: &limit, Offset: &offset})
			return err
		}, "limit=5&offset=0"},
	}
	for _, test := range tests {
		t.Run(test.name, func(t *testing.T) {
			if err := test.list(); err != nil {
				t.Fatal(err)
			}
			if rawQuery != test.want {
				t.Errorf("query = %q, want %q", rawQuery, test.want)
			}
		})
	}
}
