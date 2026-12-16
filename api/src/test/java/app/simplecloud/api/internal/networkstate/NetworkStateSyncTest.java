package app.simplecloud.api.internal.networkstate;

import app.simplecloud.api.internal.networkstate.StateFixtures.TestClock;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerMetrics;
import io.nats.client.impl.NatsMessage;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static app.simplecloud.api.internal.networkstate.StateFixtures.NETWORK_ID;
import static app.simplecloud.api.internal.networkstate.StateFixtures.batch;
import static app.simplecloud.api.internal.networkstate.StateFixtures.group;
import static app.simplecloud.api.internal.networkstate.StateFixtures.idBytes;
import static app.simplecloud.api.internal.networkstate.StateFixtures.pulse;
import static app.simplecloud.api.internal.networkstate.StateFixtures.server;
import static app.simplecloud.api.internal.networkstate.StateFixtures.snapshot;
import static build.buf.gen.simplecloud.controller.v2.StateCopyMode.STATE_COPY_MODE_ANSWER;
import static build.buf.gen.simplecloud.controller.v2.StateCopyMode.STATE_COPY_MODE_OFF;
import static build.buf.gen.simplecloud.controller.v2.StateCopyMode.STATE_COPY_MODE_SYNC;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkStateSyncTest {

    private static final String GROUP_ID = "0b6e2c4a-7d1f-4e3b-9a5c-2f8d6e1b3c7a";
    private static final String SERVER_1 = "11111111-1111-4111-8111-111111111111";
    private static final String SERVER_2 = "22222222-2222-4222-8222-222222222222";

    private final TestClock clock = new TestClock();
    private final FakeSnapshotLoader loader = new FakeSnapshotLoader();
    private final OwnWrites ownWrites = new OwnWrites();
    private final NetworkStateSync sync = new NetworkStateSync(NETWORK_ID, loader, ownWrites, clock);

    @Test
    void loadsNothingWhileTheNetworkIsOff() {
        sync.handlePulse(pulse(STATE_COPY_MODE_OFF, 3).build());

        assertTrue(loader.reasons.isEmpty());
        assertFalse(sync.findReader().isPresent());
    }

    @Test
    void keepsButDoesNotAnswerFromTheCopyInSyncMode() {
        loader.snapshots.add(snapshotWithOneServer(3));

        sync.handlePulse(pulse(STATE_COPY_MODE_SYNC, 3).build());

        assertEquals(List.of(LoadReason.START), loader.reasons);
        assertFalse(sync.findReader().isPresent());
    }

    @Test
    void answersFromTheCopyInAnswerMode() {
        startAnswering(3);

        assertTrue(sync.findReader().orElseThrow().findServer(SERVER_1).isPresent());
    }

    @Test
    void appliesBatchesThatBuildOnTheCopy() {
        startAnswering(3);

        sync.handleBatch(batch(3, 4).addServers(server(SERVER_2, GROUP_ID, 2)).addDeletedServerIds(idBytes(SERVER_1)).build());

        StateCopyReader reader = sync.findReader().orElseThrow();
        assertFalse(reader.findServer(SERVER_1).isPresent());
        assertTrue(reader.findServer(SERVER_2).isPresent());
        assertEquals(List.of(LoadReason.START), loader.reasons);
    }

    @Test
    void ignoresBatchesTheCopyAlreadyHolds() {
        startAnswering(5);

        sync.handleBatch(batch(3, 4).addServers(server(SERVER_2, GROUP_ID, 2)).build());

        assertFalse(sync.findReader().orElseThrow().findServer(SERVER_2).isPresent());
        assertEquals(List.of(LoadReason.START), loader.reasons);
    }

    @Test
    void reloadsWhenABatchSkipsARevision() {
        startAnswering(3);
        loader.snapshots.add(snapshotWithOneServer(6));

        sync.handleBatch(batch(4, 6).build());

        assertEquals(List.of(LoadReason.START, LoadReason.GAP), loader.reasons);
        assertTrue(sync.findReader().isPresent());
    }

    @Test
    void reloadsWhenAPulseNamesANewerRevision() {
        startAnswering(3);
        loader.snapshots.add(snapshotWithOneServer(4));

        sync.handlePulse(pulse(STATE_COPY_MODE_ANSWER, 4).build());

        assertEquals(List.of(LoadReason.START, LoadReason.GAP), loader.reasons);
    }

    @Test
    void reloadsWhenTheHistoryChanges() {
        startAnswering(3);
        loader.snapshots.add(snapshotWithOneServer(1));

        sync.handlePulse(pulse(STATE_COPY_MODE_ANSWER, 1).setHistoryId(43).build());

        assertEquals(List.of(LoadReason.START, LoadReason.HISTORY), loader.reasons);
    }

    @Test
    void reloadsWhenTheChecksumDiffers() {
        startAnswering(3);
        loader.snapshots.add(snapshotWithOneServer(3));

        sync.handlePulse(pulse(STATE_COPY_MODE_ANSWER, 3).setChecksum(1).build());

        assertEquals(List.of(LoadReason.START, LoadReason.CHECKSUM), loader.reasons);
    }

    @Test
    void keepsAMatchingChecksumCopy() {
        startAnswering(3);
        long checksum = server(SERVER_1, GROUP_ID, 1).build().getContentHash() ^ group(GROUP_ID, "Lobby").build().getContentHash();

        sync.handlePulse(pulse(STATE_COPY_MODE_ANSWER, 3).setChecksum(checksum).build());

        assertEquals(List.of(LoadReason.START), loader.reasons);
        assertTrue(sync.findReader().isPresent());
    }

    @Test
    void staysOnHttpAfterASecondWrongChecksumWithinTenMinutes() {
        startAnswering(3);
        loader.snapshots.add(snapshotWithOneServer(3));
        sync.handlePulse(pulse(STATE_COPY_MODE_ANSWER, 3).setChecksum(1).build());

        clock.advance(Duration.ofMinutes(1));
        sync.handlePulse(pulse(STATE_COPY_MODE_ANSWER, 3).setChecksum(1).build());

        assertFalse(sync.findReader().isPresent());
        assertEquals(List.of(LoadReason.START, LoadReason.CHECKSUM), loader.reasons);

        clock.advance(Duration.ofMinutes(9));
        loader.snapshots.add(snapshotWithOneServer(3));
        sync.handlePulse(pulse(STATE_COPY_MODE_ANSWER, 3).build());

        assertEquals(List.of(LoadReason.START, LoadReason.CHECKSUM, LoadReason.CHECKSUM), loader.reasons);
        assertTrue(sync.findReader().isPresent());
    }

    @Test
    void stopsAnsweringFifteenSecondsAfterTheLastPulse() {
        startAnswering(3);

        clock.advance(Duration.ofSeconds(15));
        assertTrue(sync.findReader().isPresent());

        clock.advance(Duration.ofMillis(1));
        assertFalse(sync.findReader().isPresent());
    }

    @Test
    void dropsTheCopyWhenTheNetworkTurnsOff() {
        startAnswering(3);

        sync.handlePulse(pulse(STATE_COPY_MODE_OFF, 3).build());
        loader.snapshots.add(snapshotWithOneServer(3));
        sync.handlePulse(pulse(STATE_COPY_MODE_ANSWER, 3).build());

        assertEquals(List.of(LoadReason.START, LoadReason.START), loader.reasons);
    }

    @Test
    void readsOverHttpUntilTheCopyShowsAnOwnWrite() {
        startAnswering(3);
        clock.advance(Duration.ofSeconds(1));

        ownWrites.recordWrite(Long.toString(StateFixtures.HISTORY_ID), "4");
        assertFalse(sync.findReader().isPresent());

        sync.handleBatch(batch(3, 4).build());
        assertTrue(sync.findReader().isPresent());
    }

    @Test
    void reloadsAfterAnOwnWriteWithoutARevision() {
        startAnswering(3);
        clock.advance(Duration.ofSeconds(1));

        ownWrites.recordWrite(null, null);
        assertFalse(sync.findReader().isPresent());

        clock.advance(Duration.ofSeconds(1));
        loader.snapshots.add(snapshotWithOneServer(3));
        sync.handlePulse(pulse(STATE_COPY_MODE_ANSWER, 3).build());

        assertEquals(List.of(LoadReason.START, LoadReason.NO_REVISION), loader.reasons);
        assertTrue(sync.findReader().isPresent());
    }

    @Test
    void retriesAFailedLoadAfterThirtySeconds() {
        sync.handlePulse(pulse(STATE_COPY_MODE_ANSWER, 3).build());
        assertFalse(sync.findReader().isPresent());

        clock.advance(Duration.ofSeconds(5));
        sync.handlePulse(pulse(STATE_COPY_MODE_ANSWER, 3).build());
        assertEquals(1, loader.reasons.size());

        clock.advance(Duration.ofSeconds(25));
        loader.snapshots.add(snapshotWithOneServer(3));
        sync.handlePulse(pulse(STATE_COPY_MODE_ANSWER, 3).build());

        assertEquals(List.of(LoadReason.START, LoadReason.START), loader.reasons);
        assertTrue(sync.findReader().isPresent());
    }

    @Test
    void refreshesTheCopyWithinThirtyFiveMinutes() {
        startAnswering(3);

        clock.advance(Duration.ofMinutes(35));
        loader.snapshots.add(snapshotWithOneServer(3));
        sync.handlePulse(pulse(STATE_COPY_MODE_ANSWER, 3).build());

        assertEquals(List.of(LoadReason.START, LoadReason.REFRESH), loader.reasons);
    }

    @Test
    void reloadsAfterAnUnreadableMessage() {
        startAnswering(3);
        loader.snapshots.add(snapshotWithOneServer(3));

        sync.handleMessage(NatsMessage.builder().subject(NETWORK_ID + ".state.v1.batch").data(new byte[]{(byte) 0xff}).build());

        assertEquals(List.of(LoadReason.START, LoadReason.UNREADABLE), loader.reasons);
    }

    @Test
    void takesServerMetricsFromEachPulse() {
        startAnswering(3);

        sync.handlePulse(pulse(STATE_COPY_MODE_ANSWER, 3).addMetrics(
                StateServerMetrics.newBuilder()
                        .setServerId(idBytes(SERVER_1))
                        .setPlayerCount(7)
        ).build());

        assertEquals(7, sync.findReader().orElseThrow().findServer(SERVER_1).orElseThrow().getPlayerCount());
    }

    private void startAnswering(long revision) {
        loader.snapshots.add(snapshotWithOneServer(revision));
        sync.handlePulse(pulse(STATE_COPY_MODE_ANSWER, revision).build());
        assertTrue(sync.findReader().isPresent());
    }

    private static NetworkState snapshotWithOneServer(long revision) {
        StateServer server = server(SERVER_1, GROUP_ID, 1).build();
        return snapshot(revision).addServerGroups(group(GROUP_ID, "Lobby")).addServers(server).build();
    }

    private static final class FakeSnapshotLoader implements SnapshotLoader {
        private final Deque<NetworkState> snapshots = new ArrayDeque<>();
        private final List<LoadReason> reasons = new ArrayList<>();

        @Override
        public NetworkState loadSnapshot(LoadReason reason) throws IOException {
            reasons.add(reason);
            NetworkState snapshot = snapshots.poll();
            if (snapshot == null) {
                throw new IOException("no snapshot");
            }
            return snapshot;
        }
    }
}
