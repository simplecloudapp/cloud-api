package simplecloud

import (
	"context"
)

func (c *GroupsClient) ConvertToPersistentServer(ctx context.Context, id, serverhostID string) (*PersistentServer, error) {
	input := ModelsConvertGroupToPersistentRequest{ServerhostId: serverhostID}
	result, err := execute(c.api.ServerGroupsAPI.ConvertGroupToPersistent(ctx).
		XNetworkID(c.networkID).
		ServerGroupId(id).
		ModelsConvertGroupToPersistentRequest(input).
		Execute())
	return mapWireResponse[PersistentServer](result, err)
}

func (c *PersistentServersClient) ConvertToGroup(ctx context.Context, id string, hosts []ModelsDeploymentHost, scaling ModelsScalingConfig) (*Group, error) {
	input := ModelsConvertPersistentToGroupRequest{
		Deployment: ModelsConversionDeployment{Hosts: hosts},
		Scaling:    scaling,
	}
	result, err := execute(c.api.PersistentServersAPI.ConvertPersistentToGroup(ctx).
		XNetworkID(c.networkID).
		PersistentServerId(id).
		ModelsConvertPersistentToGroupRequest(input).
		Execute())
	return mapWireResponse[Group](result, err)
}
