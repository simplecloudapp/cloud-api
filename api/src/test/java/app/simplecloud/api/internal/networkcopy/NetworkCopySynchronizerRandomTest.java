package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.nats.FakeNatsConnection;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StatePulse;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import build.buf.gen.simplecloud.controller.v2.StateServerMetrics;
import com.google.protobuf.ByteString;
import com.google.protobuf.MessageLite;
import io.nats.client.Connection;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okio.Buffer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;
import java.util.random.RandomGenerator;
import java.util.stream.LongStream;

import static app.simplecloud.api.internal.networkcopy.StateMessages.toUuidBytes;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A network changes at random, and the synchronizer gets its batches and pulses in random ways. In both tests, after
 * a last pulse, the synchronizer's contents must equal contents built from a fresh snapshot, and no copy may ever
 * have differed from a pulse's checksum.
 */
class NetworkCopySynchronizerRandomTest {

    private static final String NETWORK_ID = "0d000000-0000-4000-8000-000000000001";
    private static final int STEPS = 300;
    private static final int OUTAGE_STEPS = 400;

    private MockWebServer controllerHttp;
    private volatile NetworkState servedSnapshot = NetworkState.getDefaultInstance();
    private final List<String> loadReasons = new CopyOnWriteArrayList<>();
    // Moved on only right before a pulse, so no check sees a pulse grow old.
    private static final AtomicLong nanoTime = new AtomicLong();

    @BeforeEach
    void startController() throws IOException {
        controllerHttp = new MockWebServer();
        controllerHttp.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                loadReasons.add(request.getHeader("X-SC-State-Load-Reason"));
                Buffer snapshotBody = new Buffer().write(servedSnapshot.toByteArray());
                return new MockResponse().setBody(snapshotBody);
            }
        });
        controllerHttp.start();
    }

    @AfterEach
    void stopController() throws IOException {
        controllerHttp.close();
    }

    /**
     * Batches reach the synchronizer dropped, doubled or swapped.
     */
    @ParameterizedTest(name = "seed {0}")
    @ValueSource(longs = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20})
    void copyEqualsAFreshSnapshotAfterBatchesWereDroppedDoubledAndSwapped(long seed) {
        Random random = new Random(seed);
        FakeController controller = new FakeController(random);
        NetworkCopySynchronizer synchronizer = createStartedSynchronizer(FakeNatsConnection.withoutRequests());
        List<StateBatch> heldBatches = new ArrayList<>();

        for (int step = 0; step < STEPS; step++) {
            int roll = random.nextInt(100);
            if (roll < 5) {
                sendPulse(synchronizer, controller);
            } else if (roll < 6) {
                controller.startNewHistory();
            } else {
                StateBatch batch = controller.changeAtRandom();
                deliverUnreliably(synchronizer, batch, heldBatches, random);
            }
        }
        for (StateBatch held : heldBatches) {
            synchronizer.handleBatch(held);
        }
        // A copy that the first pulse drops loads at the second.
        sendPulse(synchronizer, controller);
        sendPulse(synchronizer, controller);

        assertCopyEqualsAFreshSnapshot(synchronizer, controller);
        assertNoCopyDifferedFromAPulsesChecksum();
    }

    /**
     * The NATS connection drops and comes back, and the batches published meanwhile are lost. Batches and pulses
     * wait in the dispatcher's queue, also across an outage, as jnats keeps them. jnats reports each drop and each
     * return on another thread, so the synchronizer may handle messages between a status change and its report.
     * A report always comes before the next status change, because an outage lasts longer than a report takes.
     * Whenever the copy answers, the connection must be up and the copy must hold every batch an outage lost.
     */
    @ParameterizedTest(name = "seed {0}")
    @MethodSource("listOutageSeeds")
    void copyAnswersOnlyWhileConnectedAndHoldingEveryBatchAnOutageLost(long seed) {
        Random random = new Random(seed);
        FakeController controller = new FakeController(random);
        FakeNatsConnection natsConnection = FakeNatsConnection.withoutRequests();
        NetworkCopySynchronizer synchronizer = createStartedSynchronizer(natsConnection);
        NatsDelivery natsDelivery = new NatsDelivery(synchronizer, natsConnection, controller);

        for (int step = 0; step < OUTAGE_STEPS; step++) {
            int roll = random.nextInt(100);
            if (roll < 30) {
                StateBatch batch = controller.changeAtRandom();
                servedSnapshot = controller.buildSnapshot();
                natsDelivery.publishBatch(batch);
            } else if (roll < 40) {
                StatePulse pulse = controller.buildPulse();
                servedSnapshot = controller.buildSnapshot();
                natsDelivery.publishPulse(pulse);
            } else if (roll < 85) {
                natsDelivery.handleNextQueuedMessage();
            } else if (roll < 89) {
                natsDelivery.dropOrRestoreConnection();
            } else if (roll < 99) {
                natsDelivery.reportStatusChange();
            } else {
                controller.startNewHistory();
            }
            natsDelivery.assertAnswersOnlyWhileConnectedAndHoldingEveryLostBatch();
        }
        natsDelivery.reconnectAndHandleEveryQueuedMessage();
        publishAndHandleLastPulses(natsDelivery, controller);

        assertCopyEqualsAFreshSnapshot(synchronizer, controller);
        assertNoCopyDifferedFromAPulsesChecksum();
    }

    /**
     * Writes interleave with batches, pulses, outages and history changes. A write's response names the revision of
     * its change before its batch is handled, and an event names the revision of an earlier change late, also one of an
     * ended history. Whenever the copy answers, it must hold every change it was told of.
     */
    @ParameterizedTest(name = "seed {0}")
    @MethodSource("listOutageSeeds")
    void copyAnswersOnlyWithEveryChangeAWriteOrAnEventToldOf(long seed) {
        Random random = new Random(seed);
        FakeController controller = new FakeController(random);
        FakeNatsConnection natsConnection = FakeNatsConnection.withoutRequests();
        NetworkCopySynchronizer synchronizer = createStartedSynchronizer(natsConnection);
        NatsDelivery natsDelivery = new NatsDelivery(synchronizer, natsConnection, controller);
        RevisionTeller revisionTeller = new RevisionTeller(synchronizer, controller);

        for (int step = 0; step < OUTAGE_STEPS; step++) {
            int roll = random.nextInt(100);
            if (roll < 15) {
                StateBatch batch = controller.changeAtRandom();
                servedSnapshot = controller.buildSnapshot();
                natsDelivery.publishBatch(batch);
                revisionTeller.rememberChange(batch);
            } else if (roll < 30) {
                StateBatch batch = controller.changeAtRandom();
                servedSnapshot = controller.buildSnapshot();
                natsDelivery.publishBatch(batch);
                revisionTeller.rememberChange(batch);
                revisionTeller.tellRevisionOf(batch);
            } else if (roll < 35) {
                revisionTeller.tellRevisionOfAnEarlierChange(random);
            } else if (roll < 45) {
                StatePulse pulse = controller.buildPulse();
                servedSnapshot = controller.buildSnapshot();
                natsDelivery.publishPulse(pulse);
            } else if (roll < 85) {
                natsDelivery.handleNextQueuedMessage();
            } else if (roll < 89) {
                natsDelivery.dropOrRestoreConnection();
            } else if (roll < 98) {
                natsDelivery.reportStatusChange();
            } else {
                controller.startNewHistory();
            }
            natsDelivery.assertAnswersOnlyWhileConnectedAndHoldingEveryLostBatch();
            revisionTeller.assertAnswersOnlyHoldingEveryToldChange();
        }
        natsDelivery.reconnectAndHandleEveryQueuedMessage();
        StateBatch lastBatch = controller.changeAtRandom();
        servedSnapshot = controller.buildSnapshot();
        natsDelivery.publishBatch(lastBatch);
        natsDelivery.handleEveryQueuedMessage();
        revisionTeller.rememberChange(lastBatch);
        revisionTeller.tellRevisionOf(lastBatch);
        revisionTeller.tellRevisionOfAnEarlierChange(random);
        publishAndHandleLastPulses(natsDelivery, controller);

        revisionTeller.assertAnswersOnlyHoldingEveryToldChange();
        assertCopyEqualsAFreshSnapshot(synchronizer, controller);
        assertNoCopyDifferedFromAPulsesChecksum();
    }

    // Many seeds, because some faults show only when several queued pulses meet one outage.
    static LongStream listOutageSeeds() {
        return LongStream.rangeClosed(1, 200);
    }

    private NetworkCopySynchronizer createStartedSynchronizer(FakeNatsConnection natsConnection) {
        String controllerUrl = "http://" + controllerHttp.getHostName() + ":" + controllerHttp.getPort();
        LongSupplier nanoClock = nanoTime::get;
        // Seeded, so the fresh loads come at the same pulses in every run. No pause waits.
        RandomGenerator loadRandom = new Random(0);
        LoadPause noLoadPause = duration -> {
        };
        NetworkCopySynchronizer synchronizer =
                new NetworkCopySynchronizer(new OkHttpClient(), controllerUrl, NETWORK_ID, "", nanoClock, loadRandom, noLoadPause, NetworkCopySynchronizer.REVISION_WAIT_LIMIT);
        synchronizer.start(natsConnection.connection());
        return synchronizer;
    }

    private static void assertCopyEqualsAFreshSnapshot(NetworkCopySynchronizer synchronizer, FakeController controller) {
        NetworkContents freshContents = NetworkCopy.createFromSnapshot(controller.buildSnapshot(), NETWORK_ID, 1).buildContents();
        NetworkContents copiedContents = synchronizer.findAnsweringContents();
        assertNotNull(copiedContents);
        assertEquals(freshContents.listServerSummaries(null), copiedContents.listServerSummaries(null));
        assertEquals(freshContents.listGroupSummaries(null), copiedContents.listGroupSummaries(null));
        assertEquals(freshContents.listPersistentServerSummaries(null), copiedContents.listPersistentServerSummaries(null));
    }

    // Every pulse states the checksum of the controller's state at its revision. A copy built from a snapshot and
    // batches that had another checksum at that revision would have been dropped and loaded for the checksum.
    private void assertNoCopyDifferedFromAPulsesChecksum() {
        assertFalse(loadReasons.contains("checksum"), "a copy differed from a pulse's checksum, loads: " + loadReasons);
    }

    // A copy that the first pulse drops loads at the second.
    private void publishAndHandleLastPulses(NatsDelivery natsDelivery, FakeController controller) {
        for (int pulseCount = 0; pulseCount < 2; pulseCount++) {
            StatePulse pulse = controller.buildPulse();
            servedSnapshot = controller.buildSnapshot();
            natsDelivery.publishPulse(pulse);
            natsDelivery.handleEveryQueuedMessage();
        }
    }

    // The pulse first, so a load on this pulse gets the pulse's metrics.
    private void sendPulse(NetworkCopySynchronizer synchronizer, FakeController controller) {
        StatePulse pulse = controller.buildPulse();
        servedSnapshot = controller.buildSnapshot();
        handlePulseAfterAnyRetryDelay(synchronizer, pulse);
    }

    // Copies dropped one after another make loads wait up to 5 minutes. Every fifth pulse or so then loads fresh.
    private static void handlePulseAfterAnyRetryDelay(NetworkCopySynchronizer synchronizer, StatePulse pulse) {
        nanoTime.addAndGet(LoadSchedule.LONGEST_LOAD_RETRY_DELAY.toNanos());
        synchronizer.handlePulse(pulse);
    }

    // A held batch arrives after the next one, so the two are swapped.
    private static void deliverUnreliably(NetworkCopySynchronizer synchronizer, StateBatch batch, List<StateBatch> heldBatches, Random random) {
        int roll = random.nextInt(10);
        if (roll == 0) {
            return;
        }
        if (roll == 1) {
            heldBatches.add(batch);
            return;
        }
        synchronizer.handleBatch(batch);
        if (roll == 2) {
            synchronizer.handleBatch(batch);
        }
        for (StateBatch held : heldBatches) {
            synchronizer.handleBatch(held);
        }
        heldBatches.clear();
    }

    /**
     * Delivers the controller's messages as jnats does: through the dispatcher's queue while the connection is up,
     * not at all while it is down, and with each status change reported a little later.
     */
    private static final class NatsDelivery {
        private final NetworkCopySynchronizer synchronizer;
        private final FakeNatsConnection natsConnection;
        private final FakeController controller;
        private final Deque<MessageLite> queuedMessages = new ArrayDeque<>();
        private long lastLostCommitNumber;
        private boolean connected = true;
        private boolean statusChangeUnreported;

        NatsDelivery(NetworkCopySynchronizer synchronizer, FakeNatsConnection natsConnection, FakeController controller) {
            this.synchronizer = synchronizer;
            this.natsConnection = natsConnection;
            this.controller = controller;
        }

        void publishBatch(StateBatch batch) {
            if (connected) {
                queuedMessages.add(batch);
                return;
            }
            lastLostCommitNumber = controller.findCommitNumber(batch.getHistoryId(), batch.getRevision());
        }

        void publishPulse(StatePulse pulse) {
            if (connected) {
                queuedMessages.add(pulse);
            }
        }

        void handleNextQueuedMessage() {
            MessageLite message = queuedMessages.poll();
            if (message instanceof StateBatch batch) {
                synchronizer.handleBatch(batch);
            } else if (message instanceof StatePulse pulse) {
                handlePulseAfterAnyRetryDelay(synchronizer, pulse);
            }
        }

        void handleEveryQueuedMessage() {
            while (!queuedMessages.isEmpty()) {
                handleNextQueuedMessage();
            }
        }

        void dropOrRestoreConnection() {
            reportStatusChange();
            connected = !connected;
            Connection.Status status = connected ? Connection.Status.CONNECTED : Connection.Status.RECONNECTING;
            natsConnection.setStatus(status);
            statusChangeUnreported = true;
        }

        void reportStatusChange() {
            if (statusChangeUnreported) {
                synchronizer.stopAnsweringUntilNextPulseLoads();
                statusChangeUnreported = false;
            }
        }

        void reconnectAndHandleEveryQueuedMessage() {
            if (!connected) {
                dropOrRestoreConnection();
            }
            reportStatusChange();
            handleEveryQueuedMessage();
        }

        void assertAnswersOnlyWhileConnectedAndHoldingEveryLostBatch() {
            NetworkContents contents = synchronizer.findAnsweringContents();
            if (contents == null) {
                return;
            }
            assertTrue(connected, "the copy answered while disconnected");
            long copyCommitNumber = controller.findCommitNumber(contents.historyId(), contents.revision());
            boolean holdsLostBatches = copyCommitNumber >= lastLostCommitNumber;
            assertTrue(holdsLostBatches, "the copy at commit " + copyCommitNumber + " answered without the lost commit " + lastLostCommitNumber);
        }
    }

    /**
     * Tells the synchronizer revisions as the write paths and the event dispatcher do, and checks that the copy
     * answers only while it holds every change told of.
     */
    private static final class RevisionTeller {
        private final NetworkCopySynchronizer synchronizer;
        private final FakeController controller;
        private final List<StateRevision> changeRevisions = new ArrayList<>();
        private final Set<Long> answeringHistoryIds = new HashSet<>();
        // Seen answering and later replaced by a newer history in an answering copy, so the client ended them too.
        private final Set<Long> endedHistoryIds = new HashSet<>();
        private long lastToldCommitNumber;

        RevisionTeller(NetworkCopySynchronizer synchronizer, FakeController controller) {
            this.synchronizer = synchronizer;
            this.controller = controller;
        }

        void rememberChange(StateBatch batch) {
            changeRevisions.add(new StateRevision(batch.getHistoryId(), batch.getRevision()));
        }

        void tellRevisionOf(StateBatch batch) {
            tell(new StateRevision(batch.getHistoryId(), batch.getRevision()));
        }

        void tellRevisionOfAnEarlierChange(Random random) {
            if (changeRevisions.isEmpty()) {
                return;
            }
            tell(changeRevisions.get(random.nextInt(changeRevisions.size())));
        }

        void assertAnswersOnlyHoldingEveryToldChange() {
            NetworkContents contents = synchronizer.findAnsweringContents();
            if (contents == null) {
                return;
            }
            recordAnsweringHistory(contents.historyId());
            long copyCommitNumber = controller.findCommitNumber(contents.historyId(), contents.revision());
            boolean holdsToldChanges = copyCommitNumber >= lastToldCommitNumber;
            assertTrue(holdsToldChanges, "the copy at commit " + copyCommitNumber + " answered without the told commit " + lastToldCommitNumber);
        }

        // The interrupt ends the wait at its first sleep, so the test does not wait the 3 seconds a copy that lacks
        // the revision would wait.
        private void tell(StateRevision stateRevision) {
            NetworkContents contentsBefore = synchronizer.findAnsweringContents();
            Thread.currentThread().interrupt();
            synchronizer.awaitAndRequireRevision(stateRevision);
            Thread.interrupted();
            if (contentsBefore != null && isEndedForTheClient(stateRevision.historyId())) {
                assertNotNull(synchronizer.findAnsweringContents(), "a late revision of the ended history " + stateRevision.historyId()
                        + " stopped the copy from answering, which costs a load");
            }
            long toldCommitNumber = controller.findCommitNumber(stateRevision.historyId(), stateRevision.revision());
            lastToldCommitNumber = Math.max(lastToldCommitNumber, toldCommitNumber);
        }

        private void recordAnsweringHistory(long historyId) {
            for (long answeringHistoryId : answeringHistoryIds) {
                if (answeringHistoryId < historyId) {
                    endedHistoryIds.add(answeringHistoryId);
                }
            }
            answeringHistoryIds.add(historyId);
        }

        // The client keeps only its 8 newest ended history ids. History ids count up, and the client knows none
        // above the controller's.
        private boolean isEndedForTheClient(long historyId) {
            boolean keptByTheClient = historyId > controller.historyId - RequiredRevisions.ENDED_HISTORY_ID_LIMIT;
            return endedHistoryIds.contains(historyId) && keptByTheClient;
        }
    }

    /**
     * The controller's side: items by id, a revision that counts changes, and one batch per change. A new history
     * keeps every commit, as a switchover does. Commits are numbered across histories, so a test can tell whether a
     * copy at a revision of one history holds a commit of another.
     */
    private static final class FakeController {
        private final Random random;
        private final Map<String, StateServer> stateServersById = new LinkedHashMap<>();
        private final Map<String, StateServerGroup> stateServerGroupsById = new LinkedHashMap<>();
        private final Map<String, StatePersistentServer> statePersistentServersById = new LinkedHashMap<>();
        private final Map<String, Integer> playerCountsByServerId = new LinkedHashMap<>();
        private final Map<StateRevision, Long> commitNumbersByRevision = new HashMap<>();
        private long historyId = 1;
        private long revision = 1;
        private long commitNumber;

        FakeController(Random random) {
            this.random = random;
            commitNumbersByRevision.put(new StateRevision(historyId, revision), commitNumber);
        }

        StateBatch changeAtRandom() {
            revision++;
            commitNumber++;
            commitNumbersByRevision.put(new StateRevision(historyId, revision), commitNumber);
            StateBatch.Builder batch = StateBatch.newBuilder()
                    .setHistoryId(historyId)
                    .setBaseRevision(revision - 1)
                    .setRevision(revision);
            int kind = random.nextInt(6);
            switch (kind) {
                case 0 -> batch.addServerGroups(putRandomGroup());
                case 1 -> batch.addPersistentServers(putRandomPersistentServer());
                case 2 -> batch.addDeletedServerGroupIds(toUuidBytes(removeOneOf(stateServerGroupsById, "0a")));
                case 3 -> batch.addDeletedPersistentServerIds(toUuidBytes(removeOneOf(statePersistentServersById, "0c")));
                case 4 -> batch.addDeletedServerIds(toUuidBytes(removeOneOf(stateServersById, "00")));
                default -> batch.addServers(putRandomServer());
            }
            return batch.build();
        }

        // Revisions may be handed out again in the new history.
        void startNewHistory() {
            historyId++;
            revision = random.nextInt(5);
            commitNumbersByRevision.put(new StateRevision(historyId, revision), commitNumber);
        }

        // The number of the last commit the state at this revision holds.
        long findCommitNumber(long stateHistoryId, long stateRevision) {
            return commitNumbersByRevision.get(new StateRevision(stateHistoryId, stateRevision));
        }

        StatePulse buildPulse() {
            List<StateServerMetrics> metrics = new ArrayList<>();
            for (String serverId : stateServersById.keySet()) {
                int playerCount = random.nextInt(20);
                playerCountsByServerId.put(serverId, playerCount);
                StateServerMetrics serverMetrics = StateServerMetrics.newBuilder()
                        .setServerId(toUuidBytes(serverId))
                        .setPlayerCount(playerCount)
                        .build();
                metrics.add(serverMetrics);
            }
            return StatePulse.newBuilder()
                    .setHistoryId(historyId)
                    .setRevision(revision)
                    .addAllMetrics(metrics)
                    .setCopyMode(StateCopyMode.STATE_COPY_MODE_ANSWER)
                    .setChecksum(computeChecksum())
                    .build();
        }

        private long computeChecksum() {
            long checksum = 0;
            for (StateServer stateServer : stateServersById.values()) {
                checksum ^= stateServer.getContentHash();
            }
            for (StateServerGroup stateServerGroup : stateServerGroupsById.values()) {
                checksum ^= stateServerGroup.getContentHash();
            }
            for (StatePersistentServer statePersistentServer : statePersistentServersById.values()) {
                checksum ^= statePersistentServer.getContentHash();
            }
            return checksum;
        }

        NetworkState buildSnapshot() {
            NetworkState.Builder snapshot = NetworkState.newBuilder()
                    .setHistoryId(historyId)
                    .setRevision(revision)
                    .addAllServers(stateServersById.values())
                    .addAllServerGroups(stateServerGroupsById.values())
                    .addAllPersistentServers(statePersistentServersById.values());
            for (Map.Entry<String, Integer> playerCountEntry : playerCountsByServerId.entrySet()) {
                StateServerMetrics metrics = StateServerMetrics.newBuilder()
                        .setServerId(toUuidBytes(playerCountEntry.getKey()))
                        .setPlayerCount(playerCountEntry.getValue())
                        .build();
                snapshot.addMetrics(metrics);
            }
            return snapshot.build();
        }

        private StateServerGroup putRandomGroup() {
            String id = pickId("0a");
            String name = "group-" + random.nextInt(100);
            String summaryJson = "{\"server_group_id\":\"" + id + "\",\"name\":\"" + name + "\",\"created_at\":\"2026-11-17T09:00:00Z\"}";
            String infoJson = "{\"id\":\"" + id + "\",\"name\":\"" + name + "\"}";
            StateServerGroup unhashedStateServerGroup = StateServerGroup.newBuilder()
                    .setId(toUuidBytes(id))
                    .setSummaryJson(ByteString.copyFromUtf8(summaryJson))
                    .setInfoJson(ByteString.copyFromUtf8(infoJson))
                    .build();
            StateServerGroup stateServerGroup = unhashedStateServerGroup.toBuilder()
                    .setContentHash(hashContent(unhashedStateServerGroup))
                    .build();
            stateServerGroupsById.put(id, stateServerGroup);
            return stateServerGroup;
        }

        private StatePersistentServer putRandomPersistentServer() {
            String id = pickId("0c");
            String name = "persistent-" + random.nextInt(100);
            String summaryJson = "{\"persistent_server_id\":\"" + id + "\",\"name\":\"" + name + "\",\"created_at\":\"2026-11-17T09:00:00Z\"}";
            String infoJson = "{\"id\":\"" + id + "\",\"name\":\"" + name + "\"}";
            StatePersistentServer unhashedStatePersistentServer = StatePersistentServer.newBuilder()
                    .setId(toUuidBytes(id))
                    .setSummaryJson(ByteString.copyFromUtf8(summaryJson))
                    .setInfoJson(ByteString.copyFromUtf8(infoJson))
                    .build();
            StatePersistentServer statePersistentServer = unhashedStatePersistentServer.toBuilder()
                    .setContentHash(hashContent(unhashedStatePersistentServer))
                    .build();
            statePersistentServersById.put(id, statePersistentServer);
            return statePersistentServer;
        }

        private StateServer putRandomServer() {
            String id = pickId("00");
            boolean inGroup = random.nextBoolean();
            String groupOrPersistentServerId = pickId(inGroup ? "0a" : "0c");
            List<String> states = List.of("STARTING", "AVAILABLE", "INGAME", "STOPPING");
            StateServer.Builder stateServerBuilder = StateServer.newBuilder()
                    .setId(toUuidBytes(id))
                    .setNumericalId(1 + random.nextInt(5))
                    .setState(states.get(random.nextInt(states.size())))
                    .setPropertiesJson(ByteString.copyFromUtf8("{\"n\":" + random.nextInt(100) + "}"));
            if (inGroup) {
                stateServerBuilder.setServerGroupId(toUuidBytes(groupOrPersistentServerId));
            } else {
                stateServerBuilder.setPersistentServerId(toUuidBytes(groupOrPersistentServerId));
            }
            StateServer unhashedStateServer = stateServerBuilder.build();
            StateServer stateServer = unhashedStateServer.toBuilder()
                    .setContentHash(hashContent(unhashedStateServer))
                    .build();
            stateServersById.put(id, stateServer);
            return stateServer;
        }

        // As the controller hashes: the first 8 bytes of the SHA-256 of the item without its hash.
        private static long hashContent(MessageLite unhashedItem) {
            try {
                byte[] digest = MessageDigest.getInstance("SHA-256").digest(unhashedItem.toByteArray());
                return ByteBuffer.wrap(digest).getLong();
            } catch (NoSuchAlgorithmException e) {
                throw new AssertionError(e);
            }
        }

        // Few ids, so changes often hit an item that exists.
        private String pickId(String prefix) {
            int number = random.nextInt(8);
            return prefix + "000000-0000-4000-8000-00000000000" + number;
        }

        private String removeOneOf(Map<String, ?> itemsById, String prefix) {
            String id = pickId(prefix);
            itemsById.remove(id);
            playerCountsByServerId.remove(id);
            return id;
        }
    }
}
