package simplecloud

import (
	"context"
	"fmt"
	"net/http"
)

func (c *PersistentServersClient) GetByID(ctx context.Context, id string) (*PersistentServer, *http.Response, error) {
	list := func() ([]PersistentServer, *http.Response, error) {
		return c.List(ctx, &PersistentServerQuery{IDs: []string{id}})
	}
	matches := func(server *PersistentServer) bool { return server.GetPersistentServerId() == id }
	return lookupFirst(ctx, list, matches, fmt.Sprintf("persistent server %q", id))
}

func (c *PersistentServersClient) GetByName(ctx context.Context, name string) (*PersistentServer, *http.Response, error) {
	list := func() ([]PersistentServer, *http.Response, error) {
		return c.List(ctx, &PersistentServerQuery{Names: []string{name}})
	}
	matches := func(server *PersistentServer) bool { return server.GetName() == name }
	return lookupFirst(ctx, list, matches, fmt.Sprintf("persistent server %q", name))
}
