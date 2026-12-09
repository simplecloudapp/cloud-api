package simplecloud

import (
	"context"
	"fmt"
)

type Blueprint = ModelsBlueprintSummary

type BlueprintsClient struct{ authenticatedClient }

func (c *BlueprintsClient) List(ctx context.Context) ([]Blueprint, error) {
	result, err := execute(c.api.BlueprintsAPI.ListBlueprints(ctx).
		XNetworkID(c.networkID).
		Execute())
	if err != nil || result == nil {
		return nil, err
	}
	return result.Blueprints, nil
}

func (c *BlueprintsClient) GetByID(ctx context.Context, id string) (*Blueprint, error) {
	list := func() ([]Blueprint, error) { return c.List(ctx) }
	matches := func(blueprint *Blueprint) bool { return blueprint.GetBlueprintId() == id }
	return lookupFirst(ctx, list, matches, fmt.Sprintf("blueprint %q", id))
}

func (c *BlueprintsClient) GetByName(ctx context.Context, name string) (*Blueprint, error) {
	list := func() ([]Blueprint, error) { return c.List(ctx) }
	matches := func(blueprint *Blueprint) bool { return blueprint.GetName() == name }
	return lookupFirst(ctx, list, matches, fmt.Sprintf("blueprint %q", name))
}
