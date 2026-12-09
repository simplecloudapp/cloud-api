package simplecloud

func (c *EventsClient) OnGroupCreated(handler func(*ServerGroupCreatedEvent)) (*Subscription, error) {
	return subscribeEvent(c, "event.group.created", func() *ServerGroupCreatedEvent {
		return &ServerGroupCreatedEvent{}
	}, handler)
}

func (c *EventsClient) OnGroupUpdated(handler func(*ServerGroupUpdatedEvent)) (*Subscription, error) {
	return subscribeEvent(c, "event.group.updated", func() *ServerGroupUpdatedEvent {
		return &ServerGroupUpdatedEvent{}
	}, handler)
}

func (c *EventsClient) OnGroupDeleted(handler func(*ServerGroupDeletedEvent)) (*Subscription, error) {
	return subscribeEvent(c, "event.group.deleted", func() *ServerGroupDeletedEvent {
		return &ServerGroupDeletedEvent{}
	}, handler)
}
