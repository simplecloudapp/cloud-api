package simplecloud

import (
	"context"
)

func (c *PlayersClient) Connect(ctx context.Context, id string, input ModelsConnectPlayerRequest) (*ModelsConnectPlayerResponse, error) {
	return execute(c.api.PlayersAPI.ConnectPlayer(ctx).
		XNetworkID(c.networkID).
		PlayerId(id).
		ModelsConnectPlayerRequest(input).
		Execute())
}

func (c *PlayersClient) Kick(ctx context.Context, id, reason string) (*ModelsKickPlayerResponse, error) {
	input := ModelsKickPlayerRequest{Reason: &reason}
	return execute(c.api.PlayersAPI.KickPlayer(ctx).
		XNetworkID(c.networkID).
		PlayerId(id).
		ModelsKickPlayerRequest(input).
		Execute())
}
