package simplecloud

import (
	"context"
)

func (c *ServersClient) SendCommand(ctx context.Context, id, command string) (*ModelsSendCommandResponse, error) {
	input := ModelsSendCommandRequest{Command: &command}
	return execute(c.api.ServersAPI.SendCommand(ctx).
		XNetworkID(c.networkID).
		ServerId(id).
		ModelsSendCommandRequest(input).
		Execute())
}
