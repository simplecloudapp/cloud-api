package simplecloud

import (
	"context"
)

func (c *PersistentServersClient) Create(ctx context.Context, input ModelsCreatePersistentServerRequest) (*PersistentServer, error) {
	result, err := execute(c.api.PersistentServersAPI.CreatePersistentServer(ctx).
		XNetworkID(c.networkID).
		ModelsCreatePersistentServerRequest(input).
		Execute())
	return mapWireResponse[PersistentServer](result, err)
}

func (c *PersistentServersClient) Update(ctx context.Context, id string, input ModelsPatchPersistentServerRequest) (*PersistentServer, error) {
	result, err := execute(c.api.PersistentServersAPI.PatchPersistentServer(ctx).
		XNetworkID(c.networkID).
		PersistentServerId(id).
		ModelsPatchPersistentServerRequest(input).
		Execute())
	return mapWireResponse[PersistentServer](result, err)
}

func (c *PersistentServersClient) Delete(ctx context.Context, id string) (*ModelsDeletePersistentServerResponse, error) {
	return execute(c.api.PersistentServersAPI.DeletePersistentServer(ctx).
		XNetworkID(c.networkID).
		PersistentServerId(id).
		Execute())
}

func (c *PersistentServersClient) PatchProperties(ctx context.Context, id string, properties map[string]any) (map[string]any, error) {
	input := ModelsPatchPropertiesRequest{Properties: toWireProperties(properties)}
	result, err := execute(c.api.PersistentServersAPI.PatchPersistentServerProperties(ctx).
		XNetworkID(c.networkID).
		PersistentServerId(id).
		ModelsPatchPropertiesRequest(input).
		Execute())
	if err != nil || result == nil {
		return nil, err
	}
	return fromWireProperties(result.Properties), nil
}

func (c *PersistentServersClient) DeleteProperties(ctx context.Context, id string, keys ...string) (map[string]any, error) {
	input := ModelsDeletePropertiesRequest{Keys: keys}
	result, err := execute(c.api.PersistentServersAPI.DeletePersistentServerProperties(ctx).
		XNetworkID(c.networkID).
		PersistentServerId(id).
		ModelsDeletePropertiesRequest(input).
		Execute())
	if err != nil || result == nil {
		return nil, err
	}
	return fromWireProperties(result.Properties), nil
}
