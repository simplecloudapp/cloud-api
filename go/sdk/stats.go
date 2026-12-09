package simplecloud

import (
	"context"
)

type Stats = ModelsCloudStats

type StatsClient struct{ authenticatedClient }

func (c *StatsClient) Get(ctx context.Context) (*Stats, error) {
	return execute(c.api.StatsAPI.GetStats(ctx).
		XNetworkID(c.networkID).
		Execute())
}
