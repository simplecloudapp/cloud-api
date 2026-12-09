package simplecloud

import (
	"context"
	"fmt"
	"net/http"
)

type Blueprint = ModelsBlueprintSummary

type BlueprintsClient struct{ authenticatedClient }

func (c *BlueprintsClient) List(ctx context.Context) ([]Blueprint, *http.Response, error) {
	result, response, err := c.api.BlueprintsAPI.ListBlueprints(ctx).
		XNetworkID(c.networkID).
		Execute()
	if err != nil || result == nil {
		return nil, response, err
	}
	return result.Blueprints, response, nil
}

func (c *BlueprintsClient) GetByID(ctx context.Context, id string) (*Blueprint, *http.Response, error) {
	list := func() ([]Blueprint, *http.Response, error) { return c.List(ctx) }
	matches := func(blueprint *Blueprint) bool { return blueprint.GetBlueprintId() == id }
	return lookupFirst(ctx, list, matches, fmt.Sprintf("blueprint %q", id))
}

func (c *BlueprintsClient) GetByName(ctx context.Context, name string) (*Blueprint, *http.Response, error) {
	list := func() ([]Blueprint, *http.Response, error) { return c.List(ctx) }
	matches := func(blueprint *Blueprint) bool { return blueprint.GetName() == name }
	return lookupFirst(ctx, list, matches, fmt.Sprintf("blueprint %q", name))
}
