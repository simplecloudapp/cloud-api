package simplecloud

import (
	"encoding/json"
	"fmt"

	adventurev1 "buf.build/gen/go/simplecloud/adventure/protocolbuffers/go"
	"github.com/nats-io/nats.go"
	"google.golang.org/protobuf/proto"
)

// Component is an Adventure text component in its JSON form.
type Component string

// Text returns a plain text component.
func Text(text string) Component {
	payload, _ := json.Marshal(map[string]string{"text": text})
	return Component(payload)
}

// AdventureClient sends messages, titles, sounds and boss bars to players over NATS.
type AdventureClient struct {
	nats      func() (*nats.Conn, error)
	networkID string
}

// Audience is a player, a server or a group that receives Adventure content.
type Audience struct {
	nats   func() (*nats.Conn, error)
	prefix string
}

func (c *AdventureClient) Player(id string) *Audience { return c.audience("player." + id) }

func (c *AdventureClient) Server(id string) *Audience { return c.audience("server." + id) }

func (c *AdventureClient) Group(name string) *Audience { return c.audience("group." + name) }

func (c *AdventureClient) audience(target string) *Audience {
	return &Audience{nats: c.nats, prefix: c.networkID + ".adventure." + target + "."}
}

func (a *Audience) SendMessage(message Component) error {
	return a.publish("message", &adventurev1.SendMessageRequest{Message: component(message)})
}

func (a *Audience) SendActionBar(message Component) error {
	return a.publish("actionbar", &adventurev1.SendActionbarRequest{Message: component(message)})
}

func (a *Audience) SendPlayerListHeaderAndFooter(header, footer Component) error {
	return a.publish("player-list", &adventurev1.SendPlayerListHeaderAndFooterRequest{
		Header: component(header),
		Footer: component(footer),
	})
}

func (a *Audience) publish(action string, message proto.Message) error {
	payload, err := proto.Marshal(message)
	if err != nil {
		return fmt.Errorf("simplecloud: encode %s: %w", action, err)
	}
	connection, err := a.nats()
	if err != nil {
		return err
	}
	return connection.Publish(a.prefix+action, payload)
}

func component(value Component) *adventurev1.AdventureComponent {
	return &adventurev1.AdventureComponent{Json: string(value)}
}
