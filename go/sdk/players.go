package simplecloud

import (
	"context"

	"github.com/nats-io/nats.go"
)

type Player = ModelsPlayerResponse

type PlayersClient struct {
	authenticatedClient
	nats    func() (*nats.Conn, error)
	servers *ServersClient
}

func (c *PlayersClient) GetByID(ctx context.Context, id string) (*Player, error) {
	return execute(c.api.PlayersAPI.GetPlayer(ctx).
		XNetworkID(c.networkID).
		PlayerId(id).
		Execute())
}

func (c *PlayersClient) GetByName(ctx context.Context, name string) (*Player, error) {
	return execute(c.api.PlayersAPI.GetPlayerByName(ctx).
		XNetworkID(c.networkID).
		Name(name).
		Execute())
}

func (c *PlayersClient) Online(ctx context.Context, server string) ([]Player, error) {
	request := c.api.PlayersAPI.ListOnlinePlayers(ctx).
		XNetworkID(c.networkID)
	if server != "" {
		request = request.Server(server)
	}
	result, err := execute(request.Execute())
	if err != nil || result == nil {
		return nil, err
	}

	players := make([]Player, 0, len(result.Players))
	for index := range result.Players {
		player, err := mapWireModel[Player](&result.Players[index])
		if err != nil {
			return nil, err
		}
		players = append(players, *player)
	}
	return players, nil
}

func (c *PlayersClient) OnlineCount(ctx context.Context) (int32, error) {
	result, err := execute(c.api.PlayersAPI.GetOnlinePlayerCount(ctx).
		XNetworkID(c.networkID).
		Execute())
	if err != nil || result == nil {
		return 0, err
	}
	return result.GetCount(), nil
}

func (c *PlayersClient) OnlineCountInGroup(ctx context.Context, groupName string) (int32, error) {
	servers, err := c.servers.ListByGroup(ctx, groupName)
	if err != nil {
		return 0, err
	}
	var count int32
	for index := range servers {
		count += servers[index].GetPlayerCount()
	}
	return count, nil
}
