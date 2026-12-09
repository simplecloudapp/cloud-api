package simplecloud

import (
	"context"
)

func (c *GroupsClient) StartRollingRestart(ctx context.Context, id string) (*ModelsRollingRestartResponse, error) {
	input := ModelsRollingRestartRequest{ServerGroupId: &id}
	return execute(c.api.ServerGroupsAPI.StartRollingRestart(ctx).
		XNetworkID(c.networkID).
		ModelsRollingRestartRequest(input).
		Execute())
}

func (c *GroupsClient) RollingRestartStatus(ctx context.Context, id string) (*ModelsRollingRestartStatusResponse, error) {
	return execute(c.api.ServerGroupsAPI.GetRollingRestartStatus(ctx).
		XNetworkID(c.networkID).
		GroupId(id).
		Execute())
}

func (c *GroupsClient) CancelRollingRestart(ctx context.Context, id string) (*ModelsCancelRollingRestartResponse, error) {
	return execute(c.api.ServerGroupsAPI.CancelRollingRestart(ctx).
		XNetworkID(c.networkID).
		GroupId(id).
		Execute())
}

func (c *GroupsClient) StopAllServers(ctx context.Context, id string) (int32, error) {
	result, err := execute(c.api.ServerGroupsAPI.StopAllServers(ctx).
		XNetworkID(c.networkID).
		ServerGroupId(id).
		Execute())
	if err != nil || result == nil {
		return 0, err
	}
	return result.GetServersStopped(), nil
}
