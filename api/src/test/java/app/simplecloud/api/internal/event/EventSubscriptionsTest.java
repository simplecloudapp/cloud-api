package app.simplecloud.api.internal.event;

import app.simplecloud.api.internal.event.group.GroupEventApiImpl;
import app.simplecloud.api.internal.nats.FakeNatsConnection;
import build.buf.gen.simplecloud.controller.v2.ServerGroupCreatedEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EventSubscriptionsTest {

    @Test
    void keepsDeliveringEventsAfterDecodeAndHandlerFailures() throws InterruptedException {
        FakeNatsConnection nats = FakeNatsConnection.withoutRequests();
        GroupEventApiImpl groups = new GroupEventApiImpl(nats, "network");
        List<String> received = new ArrayList<>();
        groups.onCreated(event -> {
            received.add(event.getServerGroupId());
            if (received.size() == 1) {
                throw new IllegalStateException("First callback failed");
            }
        });

        String subject = "network.event.group.created";
        nats.deliver(subject, FakeNatsConnection.reply(new byte[]{0}));
        for (String id : List.of("lobby", "game")) {
            ServerGroupCreatedEvent event = ServerGroupCreatedEvent.newBuilder().setServerGroupId(id).build();
            nats.deliver(subject, FakeNatsConnection.reply(event.toByteArray()));
        }

        assertEquals(List.of("lobby", "game"), received);
    }
}
