package simplecloud

import (
	"context"
	"errors"
	"fmt"
	"net/http"
)

func (c *ServersClient) GetByID(ctx context.Context, id string) (*Server, *http.Response, error) {
	list := func() ([]Server, *http.Response, error) { return c.List(ctx, &ServerQuery{IDs: []string{id}}) }
	return lookupFirst(ctx, list, func(server *Server) bool { return server.GetServerId() == id }, fmt.Sprintf("server %q", id))
}

func (c *ServersClient) GetByNumericalID(ctx context.Context, groupName string, numericalID int32) (*Server, *http.Response, error) {
	list := func() ([]Server, *http.Response, error) {
		return c.List(ctx, &ServerQuery{Names: []string{groupName}, NumericalIDs: []int32{numericalID}})
	}
	matches := func(server *Server) bool {
		return server.GetNumericalId() == numericalID && server.ServerGroup != nil && server.ServerGroup.GetName() == groupName
	}
	return lookupFirst(ctx, list, matches, fmt.Sprintf("server %s-%d", groupName, numericalID))
}

func (c *ServersClient) ListByGroup(ctx context.Context, groupName string) ([]Server, *http.Response, error) {
	return c.List(ctx, &ServerQuery{Names: []string{groupName}})
}

func (c *ServersClient) Current(ctx context.Context) (*Server, *http.Response, error) {
	id := CurrentRuntime().ServerID
	if id == "" {
		return nil, nil, errors.New("simplecloud: SIMPLECLOUD_UNIQUE_ID is not set")
	}
	return c.GetByID(ctx, id)
}
