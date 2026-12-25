package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;

/** One unbroken connection to the server. Messages sent between two sessions are lost. */
public record NatsSession(Connection connection, long reconnects) {
}
