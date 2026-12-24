package app.simplecloud.api.internal.networkcopy;

import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static app.simplecloud.api.internal.networkcopy.StateRows.createGroup;
import static app.simplecloud.api.internal.networkcopy.StateRows.createId;
import static app.simplecloud.api.internal.networkcopy.StateRows.createPersistentServer;
import static app.simplecloud.api.internal.networkcopy.StateRows.createServer;
import static app.simplecloud.api.internal.networkcopy.StateRows.encodeId;
import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.createBatch;
import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.createPulse;
import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.createSnapshot;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** Changes a network at random while batches get lost, arrive twice or arrive in the wrong order. */
class NetworkCopyRandomTest {

    private static final int STEPS = 300;
    private static final int IDS_PER_KIND = 5;

    // The network as the controller knows it.
    private final Map<Integer, StateServer> servers = new HashMap<>();
    private final Map<Integer, StateServerGroup> groups = new HashMap<>();
    private final Map<Integer, StatePersistentServer> persistentServers = new HashMap<>();
    private long revision = 1;

    @ParameterizedTest(name = "seed {0}")
    @ValueSource(longs = {1, 2, 3, 4, 5, 6, 7, 8})
    void theCopyEndsLikeTheNetwork(long seed) throws Exception {
        Random random = new Random(seed);
        try (SynchronizedNetwork network = new SynchronizedNetwork()) {
            network.controller.setDispatcher(new Dispatcher() {
                @Override
                public MockResponse dispatch(RecordedRequest request) {
                    return SynchronizedNetwork.createResponse(createCurrentSnapshot());
                }
            });

            for (int step = 0; step < STEPS; step++) {
                deliverUnreliably(network, changeAtRandom(random), random);
                if (random.nextInt(10) == 0) {
                    sendPulse(network);
                }
            }
            sendPulse(network);

            assertEquals(NetworkRows.createFrom(createCurrentSnapshot().build()), network.copy.getRows());
            assertEquals(revision, network.findReadableRevision());
            List<String> loadReasons = network.takeLoadReasons();
            assertFalse(loadReasons.contains("checksum"), "a copy differed without noticing it");
        }
    }

    private void deliverUnreliably(SynchronizedNetwork network, StateBatch.Builder batch, Random random)
            throws InterruptedException {
        switch (random.nextInt(20)) {
            case 0 -> {
                // Lost.
            }
            case 1 -> {
                network.receive(batch);
                network.receive(batch);
            }
            case 2 -> {
                StateBatch.Builder nextBatch = changeAtRandom(random);
                network.receive(nextBatch);
                network.receive(batch);
            }
            default -> network.receive(batch);
        }
    }

    private void sendPulse(SynchronizedNetwork network) throws InterruptedException {
        // Enough time for the next load.
        network.advance(Duration.ofSeconds(30));
        long checksum = NetworkRows.createFrom(createCurrentSnapshot().build()).calculateChecksum();
        network.receive(createPulse(revision).setChecksum(checksum));
    }

    private NetworkState.Builder createCurrentSnapshot() {
        return createSnapshot(revision)
                .addAllServers(servers.values())
                .addAllServerGroups(groups.values())
                .addAllPersistentServers(persistentServers.values());
    }

    private StateBatch.Builder changeAtRandom(Random random) {
        revision++;
        StateBatch.Builder batch = createBatch(revision - 1, revision);
        int number = random.nextInt(IDS_PER_KIND);
        boolean deletes = random.nextInt(4) == 0;
        switch (random.nextInt(3)) {
            case 0 -> changeServer(batch, 100 + number, deletes, random.nextLong());
            case 1 -> changeGroup(batch, 200 + number, deletes, random.nextLong());
            default -> changePersistentServer(batch, 300 + number, deletes, random.nextLong());
        }
        return batch;
    }

    private void changeServer(StateBatch.Builder batch, int id, boolean deletes, long contentHash) {
        if (deletes) {
            servers.remove(id);
            batch.addDeletedServerIds(encodeId(createId(id)));
            return;
        }
        StateServer server = createServer(id, id).setContentHash(contentHash).build();
        servers.put(id, server);
        batch.addServers(server);
    }

    private void changeGroup(StateBatch.Builder batch, int id, boolean deletes, long contentHash) {
        if (deletes) {
            groups.remove(id);
            batch.addDeletedServerGroupIds(encodeId(createId(id)));
            return;
        }
        StateServerGroup group = createGroup(id, "group-" + id).setContentHash(contentHash).build();
        groups.put(id, group);
        batch.addServerGroups(group);
    }

    private void changePersistentServer(StateBatch.Builder batch, int id, boolean deletes, long contentHash) {
        if (deletes) {
            persistentServers.remove(id);
            batch.addDeletedPersistentServerIds(encodeId(createId(id)));
            return;
        }
        StatePersistentServer persistentServer =
                createPersistentServer(id, "persistent-" + id).setContentHash(contentHash).build();
        persistentServers.put(id, persistentServer);
        batch.addPersistentServers(persistentServer);
    }
}
