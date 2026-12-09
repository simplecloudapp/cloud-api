package simplecloud

import (
	"context"
)

func (c *BlueprintsClient) Create(ctx context.Context, input ModelsCreateBlueprintRequest) (*Blueprint, error) {
	result, err := execute(c.api.BlueprintsAPI.CreateBlueprint(ctx).
		XNetworkID(c.networkID).
		ModelsCreateBlueprintRequest(input).
		Execute())
	return mapWireResponse[Blueprint](result, err)
}

func (c *BlueprintsClient) Update(ctx context.Context, id string, input ModelsPatchBlueprintRequest) (*Blueprint, error) {
	result, err := execute(c.api.BlueprintsAPI.PatchBlueprint(ctx).
		XNetworkID(c.networkID).
		BlueprintId(id).
		ModelsPatchBlueprintRequest(input).
		Execute())
	return mapWireResponse[Blueprint](result, err)
}

func (c *BlueprintsClient) Replace(ctx context.Context, id string, input ModelsUpdateBlueprintRequest) (*Blueprint, error) {
	result, err := execute(c.api.BlueprintsAPI.UpdateBlueprint(ctx).
		XNetworkID(c.networkID).
		BlueprintId(id).
		ModelsUpdateBlueprintRequest(input).
		Execute())
	return mapWireResponse[Blueprint](result, err)
}

func (c *BlueprintsClient) Delete(ctx context.Context, id string) (*ModelsDeleteBlueprintResponse, error) {
	return execute(c.api.BlueprintsAPI.DeleteBlueprint(ctx).
		XNetworkID(c.networkID).
		BlueprintId(id).
		Execute())
}
