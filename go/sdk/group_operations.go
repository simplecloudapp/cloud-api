package simplecloud

import (
	"context"
)

func (c *GroupsClient) Create(ctx context.Context, input ModelsCreateServerGroupRequest) (*Group, error) {
	result, err := execute(c.api.ServerGroupsAPI.CreateServerGroup(ctx).
		XNetworkID(c.networkID).
		ModelsCreateServerGroupRequest(input).
		Execute())
	return mapWireResponse[Group](result, err)
}

func (c *GroupsClient) Update(ctx context.Context, id string, input ModelsPatchServerGroupRequest) (*Group, error) {
	result, err := execute(c.api.ServerGroupsAPI.PatchServerGroup(ctx).
		XNetworkID(c.networkID).
		ServerGroupId(id).
		ModelsPatchServerGroupRequest(input).
		Execute())
	return mapWireResponse[Group](result, err)
}

func (c *GroupsClient) Delete(ctx context.Context, id string) (*ModelsDeleteServerGroupResponse, error) {
	return execute(c.api.ServerGroupsAPI.DeleteServerGroup(ctx).
		XNetworkID(c.networkID).
		ServerGroupId(id).
		Execute())
}

func (c *GroupsClient) PatchProperties(ctx context.Context, id string, properties map[string]any) (map[string]any, error) {
	result, err := execute(c.api.ServerGroupsAPI.PatchServerGroupProperties(ctx).
		XNetworkID(c.networkID).
		ServerGroupId(id).
		ModelsPatchPropertiesRequest(ModelsPatchPropertiesRequest{Properties: toWireProperties(properties)}).
		Execute())
	if err != nil || result == nil {
		return nil, err
	}
	return fromWireProperties(result.Properties), nil
}

func (c *GroupsClient) DeleteProperties(ctx context.Context, id string, keys ...string) (map[string]any, error) {
	result, err := execute(c.api.ServerGroupsAPI.DeleteServerGroupProperties(ctx).
		XNetworkID(c.networkID).
		ServerGroupId(id).
		ModelsDeletePropertiesRequest(ModelsDeletePropertiesRequest{Keys: keys}).
		Execute())
	if err != nil || result == nil {
		return nil, err
	}
	return fromWireProperties(result.Properties), nil
}

func (c *GroupsClient) StartQueue(ctx context.Context) (*ModelsListServerGroupStartQueueResponse, error) {
	return execute(c.api.ServerGroupsAPI.ListServerGroupStartQueue(ctx).
		XNetworkID(c.networkID).
		Execute())
}

func (c *GroupsClient) RequestStart(ctx context.Context, groupID string) (*ModelsQueueServerGroupStartResponse, error) {
	input := ModelsQueueServerGroupStartRequest{ServerGroupId: &groupID}
	return execute(c.api.ServerGroupsAPI.QueueServerGroupStart(ctx).
		XNetworkID(c.networkID).
		ModelsQueueServerGroupStartRequest(input).
		Execute())
}

func (c *GroupsClient) ClearStartQueue(ctx context.Context, groupID string) (*ModelsClearServerGroupStartQueueResponse, error) {
	return execute(c.api.ServerGroupsAPI.ClearServerGroupStartQueue(ctx).
		XNetworkID(c.networkID).
		ServerGroupId(groupID).
		Execute())
}
