package simplecloud

import (
	"context"
	"fmt"
)

type PlayerProfile = ModelsPlayerProfileResponse

type PlayerSession = ModelsPlayerSessionResponse

func (c *PlayersClient) Profiles(ctx context.Context, id string, limit, offset int32) ([]PlayerProfile, error) {
	request := c.api.PlayersAPI.ListPlayerProfiles(ctx).
		XNetworkID(c.networkID).
		PlayerId(id)
	if limit > 0 {
		request = request.Limit(limit)
	}
	if offset > 0 {
		request = request.Offset(offset)
	}
	result, err := execute(request.Execute())
	if err != nil || result == nil {
		return nil, err
	}
	return result.Profiles, nil
}

func (c *PlayersClient) LatestProfile(ctx context.Context, id string) (*PlayerProfile, error) {
	return execute(c.api.PlayersAPI.GetLatestPlayerProfile(ctx).
		XNetworkID(c.networkID).
		PlayerId(id).
		Execute())
}

func (c *PlayersClient) Sessions(ctx context.Context, id string, limit, offset int32) ([]PlayerSession, error) {
	request := c.api.PlayersAPI.ListPlayerSessions(ctx).
		XNetworkID(c.networkID).
		PlayerId(id)
	if limit > 0 {
		request = request.Limit(limit)
	}
	if offset > 0 {
		request = request.Offset(offset)
	}
	result, err := execute(request.Execute())
	if err != nil || result == nil {
		return nil, err
	}
	return result.Sessions, nil
}

func (c *PlayersClient) CurrentSession(ctx context.Context, id string) (*PlayerSession, error) {
	result, err := execute(c.api.PlayersAPI.GetCurrentSession(ctx).
		XNetworkID(c.networkID).
		PlayerId(id).
		Execute())
	if err != nil {
		return nil, err
	}
	if result == nil || result.Session == nil {
		return nil, fmt.Errorf("%w: current session of player %q", ErrNotFound, id)
	}
	return result.Session, nil
}
