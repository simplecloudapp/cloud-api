package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.web.JSON;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import build.buf.gen.simplecloud.controller.v2.StatePulse;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import com.google.protobuf.ByteString;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okio.Buffer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;

import static app.simplecloud.api.internal.networkcopy.StateMessages.toUuidBytes;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class NetworkCopySynchronizerDoubtTest {

    private static final String NETWORK_ID = "0d000000-0000-4000-8000-000000000001";

    private final TestClock clock = new TestClock();
    private final List<String> loadReasons = new CopyOnWriteArrayList<>();
    private final FakeController controller = new FakeController();
    private MockWebServer controllerHttp;
    private NetworkCopySynchronizer synchronizer;
    private NetworkCopy networkCopy;

    @BeforeEach
    void startControllerAndLoadTheCopy() throws IOException {
        controllerHttp = new MockWebServer();
        controllerHttp.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                loadReasons.add(request.getHeader("X-SC-State-Load-Reason"));
                Buffer snapshotBody = new Buffer().write(controller.buildSnapshot().toByteArray());
                return new MockResponse().setBody(snapshotBody);
            }
        });
        controllerHttp.start();
        String controllerUrl = "http://" + controllerHttp.getHostName() + ":" + controllerHttp.getPort();
        NetworkSnapshotLoader loader = new NetworkSnapshotLoader(new OkHttpClient(), controllerUrl, NETWORK_ID, "");
        TestBrokerConnection connection = new TestBrokerConnection();
        networkCopy = new NetworkCopy(clock, connection, NetworkCopy.REVISION_WAIT_LIMIT);
        var loadPolicy = new SnapshotLoadPolicy(clock, new Random(1));
        synchronizer = new NetworkCopySynchronizer(networkCopy, loader, loadPolicy);
        synchronizer.handlePulse(controller.buildPulse());
        assertEquals(List.of("start"), loadReasons);
        loadReasons.clear();
    }

    @AfterEach
    void stopController() throws IOException {
        controllerHttp.close();
    }

    @Test
    void lostBatchNeedsASnapshot() {
        controller.commit(); // Its batch is lost.
        synchronizer.handleBatch(controller.commit());

        assertNull(networkCopy.findReadableContents());
        assertCaughtUpAfterNextPulse("gap");
    }

    @Test
    void duplicateBatchKeepsTheCopyReadable() {
        StateBatch batch = controller.commit();
        synchronizer.handleBatch(batch);
        synchronizer.handleBatch(batch);

        assertCopyEqualsTheControllersState();
        assertCaughtUpAfterNextPulse();
    }

    @Test
    void newOwnerCanRelayOverlappingChanges() {
        synchronizer.handleBatch(controller.commit());
        controller.commit(); // The old owner stops before it relays this.
        synchronizer.handleBatch(controller.buildBatchSince(5));

        assertCopyEqualsTheControllersState();
        assertCaughtUpAfterNextPulse();
    }

    @Test
    void failoverLosesRelayedCommits() {
        synchronizer.handleBatch(controller.commit());
        synchronizer.handleBatch(controller.commit()); // The new primary lost this one.
        controller.startHistoryFrom(6);
        synchronizer.handleBatch(controller.commit());

        assertNull(networkCopy.findReadableContents());
        assertCaughtUpAfterNextPulse("history");
    }

    @Test
    void failoverLosesUnrelayedCommits() {
        tellRevisionOf(controller.commit());
        controller.startHistoryFrom(5);

        assertNull(networkCopy.findReadableContents());
        assertCaughtUpAfterNextPulse("history");
    }

    @Test
    void restoreStartsANewHistory() {
        synchronizer.handleBatch(controller.commit());
        synchronizer.handleBatch(controller.commit());
        controller.startHistoryFrom(5);
        tellRevisionOf(controller.commit()); // The first write after the restore.

        assertNull(networkCopy.findReadableContents());
        assertCaughtUpAfterNextPulse("history");
    }

    @Test
    void quietNetworkRewinds() {
        synchronizer.handleBatch(controller.commit());
        synchronizer.handleBatch(controller.commit());
        controller.startHistoryFrom(5);
        synchronizer.handlePulse(controller.buildPulse());

        assertCopyEqualsTheControllersState();
        assertCaughtUpAfterNextPulse("history");
    }

    @Test
    void snapshotIsAheadOfTheRelay() {
        StateBatch unrelayedBatch = controller.commit();
        networkCopy.recordConnectionChange();
        synchronizer.handlePulse(controller.buildPulseAt(5));
        synchronizer.handleBatch(unrelayedBatch);
        synchronizer.handlePulse(controller.buildPulseAt(5));

        assertCopyEqualsTheControllersState();
        assertCaughtUpAfterNextPulse("interruption");
    }

    @Test
    void replacementSnapshotAlsoFailsItsChecksum() {
        synchronizer.handlePulse(controller.buildPulseWithWrongChecksum());
        clock.advance(Duration.ofSeconds(5));
        synchronizer.handlePulse(controller.buildPulseWithWrongChecksum());

        assertNull(networkCopy.findReadableContents());
        assertCaughtUpAfterNextPulse("checksum", "checksum");
    }

    private void assertCaughtUpAfterNextPulse(String... expectedLoadReasons) {
        clock.advance(Duration.ofSeconds(5));
        synchronizer.handlePulse(controller.buildPulse());
        assertCopyEqualsTheControllersState();
        assertEquals(List.of(expectedLoadReasons), loadReasons);
    }

    private void assertCopyEqualsTheControllersState() {
        IndexedNetworkState state = IndexedNetworkState.createFromSnapshot(controller.buildSnapshot(), NETWORK_ID);
        NetworkContents controllerContents = new NetworkContents(state);
        NetworkContents copiedContents = networkCopy.findReadableContents();
        assertNotNull(copiedContents);
        assertEquals(JSON.serialize(controllerContents.listServers(null)), JSON.serialize(copiedContents.listServers(null)));
    }

    private void tellRevisionOf(StateBatch batch) {
        // End the wait immediately when the revision has not arrived yet.
        Thread.currentThread().interrupt();
        networkCopy.awaitEventRevision(new StateRevision(batch.getHistoryId(), batch.getRevision()));
        Thread.interrupted();
    }

    /**
     * The controller's side: servers by id at each revision of the current history. A new history starts from the
     * state at one revision of the old one, as a failover that lost the later commits or a restore does.
     */
    static final class FakeController {
        private final Map<Long, Map<String, StateServer>> stateServersByRevision = new HashMap<>();
        private long historyId = 1;
        private long revision = 5;
        private long lastContentHash;

        FakeController() {
            Map<String, StateServer> stateServersById = new LinkedHashMap<>();
            putServer(stateServersById, 1, 1);
            putServer(stateServersById, 2, 2);
            stateServersByRevision.put(revision, stateServersById);
        }

        StateBatch commit() {
            Map<String, StateServer> stateServersById = new LinkedHashMap<>(stateServersByRevision.get(revision));
            revision++;
            StateServer changedServer = putServer(stateServersById, (int) (revision % 3), revision);
            stateServersByRevision.put(revision, stateServersById);
            return StateBatch.newBuilder()
                    .setHistoryId(historyId)
                    .setBaseRevision(revision - 1)
                    .setRevision(revision)
                    .addServers(changedServer)
                    .build();
        }

        // As a new owner sends it when it relays from an older revision than the old owner did.
        StateBatch buildBatchSince(long baseRevision) {
            Map<String, StateServer> baseServersById = stateServersByRevision.get(baseRevision);
            StateBatch.Builder batch = StateBatch.newBuilder()
                    .setHistoryId(historyId)
                    .setBaseRevision(baseRevision)
                    .setRevision(revision);
            for (Map.Entry<String, StateServer> headServerEntry : stateServersByRevision.get(revision).entrySet()) {
                StateServer baseServer = baseServersById.get(headServerEntry.getKey());
                boolean changed = !headServerEntry.getValue().equals(baseServer);
                if (changed) {
                    batch.addServers(headServerEntry.getValue());
                }
            }
            return batch.build();
        }

        void startHistoryFrom(long keptRevision) {
            Map<String, StateServer> keptServersById = stateServersByRevision.get(keptRevision);
            stateServersByRevision.clear();
            stateServersByRevision.put(keptRevision, keptServersById);
            historyId++;
            revision = keptRevision;
        }

        StatePulse buildPulse() {
            return buildPulseAt(revision);
        }

        // As the relay states a revision it relayed, which may be behind the head.
        StatePulse buildPulseAt(long relayedRevision) {
            return StatePulse.newBuilder()
                    .setHistoryId(historyId)
                    .setRevision(relayedRevision)
                    .setCopyMode(StateCopyMode.STATE_COPY_MODE_ANSWER)
                    .setChecksum(computeChecksum(stateServersByRevision.get(relayedRevision)))
                    .build();
        }

        // As a controller of another version that renders a row differently states it.
        StatePulse buildPulseWithWrongChecksum() {
            StatePulse pulse = buildPulse();
            return pulse.toBuilder()
                    .setChecksum(~pulse.getChecksum())
                    .build();
        }

        NetworkState buildSnapshot() {
            return NetworkState.newBuilder()
                    .setCopyMode(StateCopyMode.STATE_COPY_MODE_ANSWER)
                    .setHistoryId(historyId)
                    .setRevision(revision)
                    .addAllServers(stateServersByRevision.get(revision).values())
                    .build();
        }

        // Any number that differs from all others will do: the copy only stores it.
        private StateServer putServer(Map<String, StateServer> stateServersById, int serverNumber, long numericalId) {
            lastContentHash++;
            String id = "00000000-0000-4000-8000-00000000000" + serverNumber;
            StateServer stateServer = StateServer.newBuilder()
                    .setId(toUuidBytes(id))
                    .setNumericalId((int) numericalId)
                    .setState("AVAILABLE")
                    .setPropertiesJson(ByteString.copyFromUtf8("{}"))
                    .setContentHash(lastContentHash)
                    .build();
            stateServersById.put(id, stateServer);
            return stateServer;
        }

        private static long computeChecksum(Map<String, StateServer> stateServersById) {
            long checksum = 0;
            for (StateServer stateServer : stateServersById.values()) {
                checksum ^= stateServer.getContentHash();
            }
            return checksum;
        }
    }
}
