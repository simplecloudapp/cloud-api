package simplecloud

import (
	"context"
)

func (c *ServersClient) Stop(ctx context.Context, id string) (*ModelsStopServerResponse, error) {
	return execute(c.api.ServersAPI.StopServer(ctx).
		XNetworkID(c.networkID).
		ServerId(id).
		Execute())
}

func (c *ServersClient) Update(ctx context.Context, id string, input ModelsPatchServerRequest) (*Server, error) {
	result, err := execute(c.api.ServersAPI.PatchServer(ctx).
		XNetworkID(c.networkID).
		ServerId(id).
		ModelsPatchServerRequest(input).
		Execute())
	if err != nil || result == nil {
		return nil, err
	}
	return result.Server, nil
}

func (c *ServersClient) PatchProperties(ctx context.Context, id string, properties map[string]any) (map[string]any, error) {
	input := ModelsPatchPropertiesRequest{Properties: toWireProperties(properties)}
	result, err := execute(c.api.ServersAPI.PatchServerProperties(ctx).
		XNetworkID(c.networkID).
		ServerId(id).
		ModelsPatchPropertiesRequest(input).
		Execute())
	if err != nil || result == nil {
		return nil, err
	}
	return fromWireProperties(result.Properties), nil
}

func (c *ServersClient) DeleteProperties(ctx context.Context, id string, keys ...string) (map[string]any, error) {
	input := ModelsDeletePropertiesRequest{Keys: keys}
	result, err := execute(c.api.ServersAPI.DeleteServerProperties(ctx).
		XNetworkID(c.networkID).
		ServerId(id).
		ModelsDeletePropertiesRequest(input).
		Execute())
	if err != nil || result == nil {
		return nil, err
	}
	return fromWireProperties(result.Properties), nil
}
