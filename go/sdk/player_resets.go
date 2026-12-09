package simplecloud

import (
	"context"
)

func (c *PlayersClient) ResetOnlineTime(ctx context.Context, id string) (*Player, error) {
	return c.SetOnlineTime(ctx, id, 0)
}

func (c *PlayersClient) ResetFirstSeen(ctx context.Context, id string) (*Player, error) {
	reset := true
	return c.patch(ctx, id, ModelsPatchPlayerRequest{ResetFirstSeen: &reset})
}

func (c *PlayersClient) ResetLastSeen(ctx context.Context, id string) (*Player, error) {
	reset := true
	return c.patch(ctx, id, ModelsPatchPlayerRequest{ResetLastSeen: &reset})
}

func (c *PlayersClient) patch(ctx context.Context, id string, input ModelsPatchPlayerRequest) (*Player, error) {
	return execute(c.api.PlayersAPI.PatchPlayer(ctx).
		XNetworkID(c.networkID).
		PlayerId(id).
		ModelsPatchPlayerRequest(input).
		Execute())
}
