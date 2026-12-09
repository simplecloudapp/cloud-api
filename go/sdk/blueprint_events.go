package simplecloud

func (c *EventsClient) OnBlueprintCreated(handler func(*BlueprintCreatedEvent)) (*Subscription, error) {
	return subscribeEvent(c, "event.blueprint.created", func() *BlueprintCreatedEvent { return &BlueprintCreatedEvent{} }, handler)
}

func (c *EventsClient) OnBlueprintUpdated(handler func(*BlueprintUpdatedEvent)) (*Subscription, error) {
	return subscribeEvent(c, "event.blueprint.updated", func() *BlueprintUpdatedEvent { return &BlueprintUpdatedEvent{} }, handler)
}

func (c *EventsClient) OnBlueprintDeleted(handler func(*BlueprintDeletedEvent)) (*Subscription, error) {
	return subscribeEvent(c, "event.blueprint.deleted", func() *BlueprintDeletedEvent { return &BlueprintDeletedEvent{} }, handler)
}
