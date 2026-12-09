package simplecloud

import (
	"context"
)

func (c *PlayersClient) PatchProperties(ctx context.Context, id string, properties map[string]string) (map[string]string, error) {
	input := ModelsUpdatePlayerPropertiesRequest{Properties: &properties}
	result, err := execute(c.api.PlayersAPI.PatchPlayerProperties(ctx).
		XNetworkID(c.networkID).
		PlayerId(id).
		ModelsUpdatePlayerPropertiesRequest(input).
		Execute())
	if err != nil || result == nil {
		return nil, err
	}
	return result.GetProperties(), nil
}

func (c *PlayersClient) Properties(ctx context.Context, id string) (map[string]string, error) {
	result, err := execute(c.api.PlayersAPI.GetPlayerProperties(ctx).
		XNetworkID(c.networkID).
		PlayerId(id).
		Execute())
	if err != nil || result == nil {
		return nil, err
	}
	return result.GetProperties(), nil
}

func (c *PlayersClient) DeleteProperties(ctx context.Context, id string, keys ...string) (map[string]string, error) {
	input := ModelsDeletePlayerPropertiesRequest{Keys: keys}
	_, err := execute(c.api.PlayersAPI.DeletePlayerProperties(ctx).
		XNetworkID(c.networkID).
		PlayerId(id).
		ModelsDeletePlayerPropertiesRequest(input).
		Execute())
	if err != nil {
		return nil, err
	}
	return c.Properties(ctx, id)
}
