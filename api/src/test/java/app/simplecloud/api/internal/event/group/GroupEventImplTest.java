package app.simplecloud.api.internal.event.group;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupServerType;
import build.buf.gen.simplecloud.controller.v2.BaseServerConfig;
import build.buf.gen.simplecloud.controller.v2.ScalingConfig;
import build.buf.gen.simplecloud.controller.v2.ServerGroupConfig;
import build.buf.gen.simplecloud.controller.v2.ServerGroupCreatedEvent;
import build.buf.gen.simplecloud.controller.v2.ServerGroupDeletedEvent;
import build.buf.gen.simplecloud.controller.v2.ServerGroupUpdatedEvent;
import build.buf.gen.simplecloud.controller.v2.ServerType;
import org.junit.jupiter.api.Test;

class GroupEventImplTest {

    private static final ServerGroupConfig CONFIG = ServerGroupConfig.newBuilder()
            .setBaseConfig(BaseServerConfig.newBuilder()
                    .setName("lobby")
                    .setType(ServerType.SERVER_TYPE_SERVER)
                    .setMaxMemory(2048)
                    .setActive(true)
                    .putProperties("motd", "\"hello\""))
            .setScaling(ScalingConfig.newBuilder().setMinServers(2))
            .build();

    @Test
    void createdEventCarriesTheGroupFromTheEventConfig() {
        Group group = new GroupCreatedEventImpl(ServerGroupCreatedEvent.newBuilder()
                        .setServerGroupId("group-1")
                        .setConfig(CONFIG)
                        .build())
                .getGroup();

        assertEquals("group-1", group.getServerGroupId());
        assertEquals("lobby", group.getName());
        assertEquals(GroupServerType.SERVER, group.getType());
        assertEquals(2048, group.getMaxMemory());
        assertEquals(true, group.isActive());
        assertEquals("hello", group.getProperties().get("motd"));
        assertEquals(2, group.getScaling().getMinServers());
    }

    @Test
    void updatedEventCarriesTheGroupFromTheEventConfig() {
        Group group = new GroupUpdatedEventImpl(ServerGroupUpdatedEvent.newBuilder()
                        .setServerGroupId("group-1")
                        .setConfig(CONFIG)
                        .build())
                .getGroup();

        assertEquals("lobby", group.getName());
        assertEquals(2048, group.getMaxMemory());
    }

    @Test
    void deletedEventCarriesTheGroupAsItWas() {
        Group group = new GroupDeletedEventImpl(ServerGroupDeletedEvent.newBuilder()
                        .setServerGroupId("group-1")
                        .setConfig(CONFIG)
                        .build())
                .getGroup();

        assertEquals("lobby", group.getName());
    }

    @Test
    void deletedEventWithoutConfigHasNoGroup() {
        assertNull(new GroupDeletedEventImpl(ServerGroupDeletedEvent.newBuilder()
                        .setServerGroupId("group-1")
                        .build())
                .getGroup());
    }

    @Test
    void eventWithoutConfigHasNoGroup() {
        GroupUpdatedEventImpl event = new GroupUpdatedEventImpl(
                ServerGroupUpdatedEvent.newBuilder().setServerGroupId("group-1").build());

        assertThrows(IllegalStateException.class, event::getGroup);
    }
}
