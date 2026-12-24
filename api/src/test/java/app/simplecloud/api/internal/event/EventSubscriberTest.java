package app.simplecloud.api.internal.event;

import app.simplecloud.api.internal.event.group.GroupEventApiImpl;
import app.simplecloud.api.internal.nats.FakeNatsClient;
import app.simplecloud.api.internal.networkcopy.NetworkCopies;
import build.buf.gen.simplecloud.controller.v2.ServerGroupCreatedEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EventSubscriberTest {

    @Test
    void keepsDeliveringEventsAfterDecodeAndHandlerFailures() throws InterruptedException {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        GroupEventApiImpl groups = new GroupEventApiImpl(
                new EventSubscriber(natsClient, NetworkCopies.createEmpty(), "network", "group")
        );
        List<String> received = new ArrayList<>();
        groups.onCreated(event -> {
            received.add(event.getServerGroupId());
            if (received.size() == 1) {
                throw new IllegalStateException("First callback failed");
            }
        });

        String subject = "network.event.group.created";
        natsClient.deliver(subject, FakeNatsClient.reply(new byte[]{0}));
        for (String id : List.of("lobby", "game")) {
            ServerGroupCreatedEvent event = ServerGroupCreatedEvent.newBuilder().setServerGroupId(id).build();
            natsClient.deliver(subject, FakeNatsClient.reply(event.toByteArray()));
        }

        assertEquals(List.of("lobby", "game"), received);
    }
}
