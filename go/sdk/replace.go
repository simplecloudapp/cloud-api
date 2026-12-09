package simplecloud

import (
	"context"
)

func (c *GroupsClient) Replace(ctx context.Context, id string, input ModelsUpdateServerGroupRequest) (*Group, error) {
	result, err := execute(c.api.ServerGroupsAPI.UpdateServerGroup(ctx).
		XNetworkID(c.networkID).
		ServerGroupId(id).
		ModelsUpdateServerGroupRequest(input).
		Execute())
	return mapWireResponse[Group](result, err)
}

func (c *PersistentServersClient) Replace(ctx context.Context, id string, input ModelsUpdatePersistentServerRequest) (*PersistentServer, error) {
	result, err := execute(c.api.PersistentServersAPI.UpdatePersistentServer(ctx).
		XNetworkID(c.networkID).
		PersistentServerId(id).
		ModelsUpdatePersistentServerRequest(input).
		Execute())
	return mapWireResponse[PersistentServer](result, err)
}
