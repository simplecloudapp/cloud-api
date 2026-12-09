package simplecloud

import (
	"fmt"

	"github.com/nats-io/nats.go"
	"google.golang.org/protobuf/proto"
)

// Subscription is an event subscription. Unsubscribe stops it at once, Drain after the pending events.
type Subscription struct {
	subscription *nats.Subscription
}

func (s *Subscription) Unsubscribe() error { return s.subscription.Unsubscribe() }

func (s *Subscription) Drain() error { return s.subscription.Drain() }

func subscribeEvent[T proto.Message](events *EventsClient, suffix string, factory func() T, handler func(T)) (*Subscription, error) {
	if handler == nil {
		return nil, fmt.Errorf("simplecloud: event handler for %s must not be nil", suffix)
	}
	connection, err := events.client.NATS()
	if err != nil {
		return nil, err
	}
	subject := events.client.NetworkID() + "." + suffix
	subscription, err := connection.Subscribe(subject, func(message *nats.Msg) {
		event := factory()
		if err := proto.Unmarshal(message.Data, event); err != nil {
			events.reportError(subject, fmt.Errorf("decode event: %w", err))
			return
		}
		handler(event)
	})
	if err != nil {
		return nil, err
	}
	return &Subscription{subscription: subscription}, nil
}
