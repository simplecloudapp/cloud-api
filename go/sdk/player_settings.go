package simplecloud

import (
	"context"
)

type PlayerClientSettings = ModelsPlayerClientSettingsResponse

func (c *PlayersClient) ClientSettings(ctx context.Context, id string) (*PlayerClientSettings, error) {
	return execute(c.api.PlayersAPI.GetClientSettings(ctx).
		XNetworkID(c.networkID).
		PlayerId(id).
		Execute())
}

func (c *PlayersClient) UpdateClientSettings(ctx context.Context, id string, input ModelsUpdateClientSettingsRequest) (*PlayerClientSettings, error) {
	result, err := execute(c.api.PlayersAPI.UpdateClientSettings(ctx).
		XNetworkID(c.networkID).
		PlayerId(id).
		ModelsUpdateClientSettingsRequest(input).
		Execute())
	if err != nil || result == nil {
		return nil, err
	}
	return result.Settings, nil
}
