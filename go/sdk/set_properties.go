package simplecloud

import (
	"context"
)

func (c *GroupsClient) SetProperties(ctx context.Context, id string, properties map[string]any) (map[string]any, error) {
	input := ModelsUpdatePropertiesRequest{Properties: toWireProperties(properties)}
	result, err := execute(c.api.ServerGroupsAPI.UpdateServerGroupProperties(ctx).
		XNetworkID(c.networkID).
		ServerGroupId(id).
		ModelsUpdatePropertiesRequest(input).
		Execute())
	if err != nil || result == nil {
		return nil, err
	}
	return fromWireProperties(result.Properties), nil
}

func (c *ServersClient) SetProperties(ctx context.Context, id string, properties map[string]any) (map[string]any, error) {
	input := ModelsUpdatePropertiesRequest{Properties: toWireProperties(properties)}
	result, err := execute(c.api.ServersAPI.UpdateServerProperties(ctx).
		XNetworkID(c.networkID).
		ServerId(id).
		ModelsUpdatePropertiesRequest(input).
		Execute())
	if err != nil || result == nil {
		return nil, err
	}
	return fromWireProperties(result.Properties), nil
}

func (c *PersistentServersClient) SetProperties(ctx context.Context, id string, properties map[string]any) (map[string]any, error) {
	input := ModelsUpdatePropertiesRequest{Properties: toWireProperties(properties)}
	result, err := execute(c.api.PersistentServersAPI.UpdatePersistentServerProperties(ctx).
		XNetworkID(c.networkID).
		PersistentServerId(id).
		ModelsUpdatePropertiesRequest(input).
		Execute())
	if err != nil || result == nil {
		return nil, err
	}
	return fromWireProperties(result.Properties), nil
}
