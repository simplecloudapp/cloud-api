package simplecloud

func (c *EventsClient) OnPlayerLogin(handler func(*PlayerLoginEvent)) (*Subscription, error) {
	return subscribeEvent(c, "event.player.login", func() *PlayerLoginEvent { return &PlayerLoginEvent{} }, handler)
}

func (c *EventsClient) OnPlayerDisconnect(handler func(*PlayerDisconnectEvent)) (*Subscription, error) {
	return subscribeEvent(c, "event.player.disconnect", func() *PlayerDisconnectEvent { return &PlayerDisconnectEvent{} }, handler)
}

func (c *EventsClient) OnPlayerServerSwitch(handler func(*PlayerServerSwitchEvent)) (*Subscription, error) {
	return subscribeEvent(c, "event.player.server-switch", func() *PlayerServerSwitchEvent {
		return &PlayerServerSwitchEvent{}
	}, handler)
}

func (c *EventsClient) OnPlayerKick(handler func(*PlayerKickEvent)) (*Subscription, error) {
	return subscribeEvent(c, "event.player.kick", func() *PlayerKickEvent { return &PlayerKickEvent{} }, handler)
}

func (c *EventsClient) OnPlayerProfileChanged(handler func(*PlayerProfileChangedEvent)) (*Subscription, error) {
	return subscribeEvent(c, "event.player.profile-changed", func() *PlayerProfileChangedEvent {
		return &PlayerProfileChangedEvent{}
	}, handler)
}

func (c *EventsClient) OnPlayerClientSettingsUpdated(handler func(*PlayerClientSettingsUpdatedEvent)) (*Subscription, error) {
	return subscribeEvent(c, "event.player.client-settings-updated", func() *PlayerClientSettingsUpdatedEvent {
		return &PlayerClientSettingsUpdatedEvent{}
	}, handler)
}

func (c *EventsClient) OnPlayerPropertiesUpdated(handler func(*PlayerPropertiesUpdatedEvent)) (*Subscription, error) {
	return subscribeEvent(c, "event.player.properties-updated", func() *PlayerPropertiesUpdatedEvent {
		return &PlayerPropertiesUpdatedEvent{}
	}, handler)
}
