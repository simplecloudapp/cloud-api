package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.ScalingConfig;
import app.simplecloud.api.server.Server;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import org.junit.jupiter.api.Test;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import static app.simplecloud.api.internal.networkcopy.FakeStateController.NETWORK_ID;
import static app.simplecloud.api.internal.networkcopy.TestStates.CREATED_AT_MICROS;
import static app.simplecloud.api.internal.networkcopy.TestStates.batch;
import static app.simplecloud.api.internal.networkcopy.TestStates.group;
import static app.simplecloud.api.internal.networkcopy.TestStates.id;
import static app.simplecloud.api.internal.networkcopy.TestStates.json;
import static app.simplecloud.api.internal.networkcopy.TestStates.metrics;
import static app.simplecloud.api.internal.networkcopy.TestStates.persistentServer;
import static app.simplecloud.api.internal.networkcopy.TestStates.server;
import static app.simplecloud.api.internal.networkcopy.TestStates.snapshot;
import static app.simplecloud.api.internal.networkcopy.TestStates.uuid;
import static build.buf.gen.simplecloud.controller.v2.StateCopyMode.STATE_COPY_MODE_ANSWER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class NetworkCopyTest {

    @Test
    void listsServersByGroupWithPersistentServersLastThenByNumericalIdThenById() throws Exception {
        String lowerGroup = id(1);
        String higherGroup = id(2);
        NetworkCopy copy = copyOf(snapshot(STATE_COPY_MODE_ANSWER, 1)
                .addServers(server(id(16)).setPersistentServerId(uuid(id(3))).setNumericalId(1))
                .addServers(server(id(15)).setServerGroupId(uuid(higherGroup)).setNumericalId(1))
                .addServers(server(id(14)).setServerGroupId(uuid(lowerGroup)).setNumericalId(2))
                .addServers(server(id(13)).setServerGroupId(uuid(lowerGroup)).setNumericalId(1))
                .addServers(server(id(12)).setServerGroupId(uuid(lowerGroup)).setNumericalId(1))
                .build());

        assertEquals(List.of(id(12), id(13), id(14), id(15), id(16)), serverIds(copy.servers()));
    }

    @Test
    void listsGroupsAndPersistentServersNewestFirstThenById() throws Exception {
        NetworkCopy copy = copyOf(snapshot(STATE_COPY_MODE_ANSWER, 1)
                .addServerGroups(group(id(1), "older").setCreatedAtMicros(CREATED_AT_MICROS))
                .addServerGroups(group(id(3), "newer-b").setCreatedAtMicros(CREATED_AT_MICROS + 1))
                .addServerGroups(group(id(2), "newer-a").setCreatedAtMicros(CREATED_AT_MICROS + 1))
                .addPersistentServers(persistentServer(id(4), "older").setCreatedAtMicros(CREATED_AT_MICROS))
                .addPersistentServers(persistentServer(id(5), "newer").setCreatedAtMicros(CREATED_AT_MICROS + 1))
                .build());

        assertEquals(List.of("newer-a", "newer-b", "older"),
                copy.groups().stream().map(Group::getName).toList());
        assertEquals(List.of(id(5), id(4)),
                copy.persistentServers().stream().map(CopiedPersistentServer::getPersistentServerId).toList());
    }

    @Test
    void aBatchLeavesEarlierCopiesAndTheirServersAsTheyWere() throws Exception {
        NetworkCopy before = copyOf(snapshot(STATE_COPY_MODE_ANSWER, 1)
                .addServers(server(id(1)).setMaxPlayers(20))
                .addServers(server(id(2)))
                .build());
        Server serverBefore = before.findServer(id(1)).orElseThrow();

        NetworkCopy after = before.withBatch(StateMessages.readBatch(batch(1, 2)
                .addServers(server(id(1)).setMaxPlayers(50))
                .addDeletedServerIds(uuid(id(2)))
                .build().toByteArray()));

        assertEquals(50, after.findServer(id(1)).orElseThrow().getMaxPlayers());
        assertEquals(List.of(id(1)), serverIds(after.servers()));
        assertEquals(20, serverBefore.getMaxPlayers());
        assertEquals(List.of(id(1), id(2)), serverIds(before.servers()));
    }

    @Test
    void sumsThePlayersOfAPersistentServerOverItsAvailableAndInGameServers() throws Exception {
        String persistentServerId = id(1);
        NetworkCopy copy = copyOf(snapshot(STATE_COPY_MODE_ANSWER, 1)
                .addPersistentServers(persistentServer(persistentServerId, "survival"))
                .addServers(server(id(2)).setPersistentServerId(uuid(persistentServerId)).setState("AVAILABLE"))
                .addServers(server(id(3)).setPersistentServerId(uuid(persistentServerId)).setState("INGAME"))
                .addServers(server(id(4)).setPersistentServerId(uuid(persistentServerId)).setState("STOPPING"))
                .addMetrics(metrics(id(2), 3))
                .addMetrics(metrics(id(3), 4))
                .addMetrics(metrics(id(4), 100))
                .build());

        assertEquals(7, copy.findPersistentServer(persistentServerId).orElseThrow().getPlayerCount());
    }

    @Test
    void readsAnUnsignedPlayerCountBeyondTheIntRangeAsTheLargestInt() throws Exception {
        NetworkCopy copy = copyOf(snapshot(STATE_COPY_MODE_ANSWER, 1)
                .addServers(server(id(1)))
                .addMetrics(metrics(id(1), -1))
                .build());

        assertEquals(Integer.MAX_VALUE, copy.findServer(id(1)).orElseThrow().getPlayerCount());
    }

    @Test
    void theChecksumIsTheXorOfTheContentHashesOfAllItems() throws Exception {
        NetworkCopy copy = copyOf(snapshot(STATE_COPY_MODE_ANSWER, 1)
                .addServers(server(id(1)).setContentHash(0b0001))
                .addServerGroups(group(id(2), "lobby").setContentHash(0b0110))
                .addPersistentServers(persistentServer(id(3), "survival").setContentHash(0b1100))
                .build());

        assertEquals(0b1011, copy.checksum());
        NetworkCopy withoutGroup = copy.withBatch(StateMessages.readBatch(batch(1, 2)
                .addDeletedServerGroupIds(uuid(id(2)))
                .build().toByteArray()));
        assertEquals(0b1101, withoutGroup.checksum());
    }

    @Test
    @SuppressWarnings("unchecked")
    void returnsReadOnlyPropertiesAndTagsAndConfigurationsThePluginMayChange() throws Exception {
        NetworkCopy copy = copyOf(snapshot(STATE_COPY_MODE_ANSWER, 1)
                .addServerGroups(group(id(1), "lobby")
                        .addTags("main")
                        .setPropertiesJson(json("{\"motd\":{\"lines\":[\"hello\"]}}"))
                        .setScalingJson(json("{\"min_servers\":1,\"max_servers\":4,\"scaling_mode\":\"SLOTS\"}")))
                .build());
        Group group = copy.findGroup(id(1)).orElseThrow();

        Map<String, Object> properties = group.getProperties();
        assertNotNull(properties);
        Map<String, Object> motd = (Map<String, Object>) properties.get("motd");
        List<Object> lines = (List<Object>) motd.get("lines");
        assertThrows(UnsupportedOperationException.class, () -> properties.put("other", 1));
        assertThrows(UnsupportedOperationException.class, () -> motd.put("other", 1));
        assertThrows(UnsupportedOperationException.class, () -> lines.add("other"));
        assertThrows(UnsupportedOperationException.class, () -> group.getTags().add("other"));

        ScalingConfig scaling = group.getScaling();
        assertNotNull(scaling);
        scaling.setMaxServers(40);
        assertEquals(4, group.getScaling().getMaxServers());
        assertSame(group, copy.findGroup(id(1)).orElseThrow());
    }

    private static NetworkCopy copyOf(NetworkState snapshot) throws UnreadableStateException {
        return NetworkCopy.of(NETWORK_ID, StateMessages.readSnapshot(snapshot.toByteArray()));
    }

    private static List<String> serverIds(Collection<CopiedServer> servers) {
        return servers.stream().map(Server::getServerId).toList();
    }
}
