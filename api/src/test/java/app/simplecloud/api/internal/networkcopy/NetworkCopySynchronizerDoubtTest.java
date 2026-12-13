package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.web.JSON;
import app.simplecloud.api.internal.nats.FakeNatsConnection;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static app.simplecloud.api.internal.networkcopy.StateMessages.toUuidBytes;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * In doubt, reads go over HTTP. Each case starts with a copy loaded at revision 5 and runs its steps. Then reads must
 * go where the table says. Five seconds and one pulse later, the copy must equal the controller's state, and the
 * loads after the first must have given the reasons the table lists.
 */
class NetworkCopySynchronizerDoubtTest {

    private static final String NETWORK_ID = "0d000000-0000-4000-8000-000000000001";

    private enum Reads {
        HTTP,
        COPY
    }

    static Stream<Arguments> listDoubtCases() {
        return Stream.of(
                Arguments.of("lost batch", defineSteps(setup -> {
                    setup.controller.commit(); // Its batch is lost.
                    setup.deliver(setup.controller.commit());
                }), Reads.HTTP, List.of("gap")),
                Arguments.of("doubled batch", defineSteps(setup -> {
                    StateBatch batch = setup.controller.commit();
                    setup.deliver(batch);
                    setup.deliver(batch);
                }), Reads.COPY, List.of()),
                Arguments.of("owner change", defineSteps(setup -> {
                    setup.deliver(setup.controller.commit());
                    setup.controller.commit(); // The old owner stops before it relays this.
                    setup.deliver(setup.controller.buildBatchSince(5));
                }), Reads.COPY, List.of()),
                Arguments.of("failover that lost relayed commits", defineSteps(setup -> {
                    setup.deliver(setup.controller.commit());
                    setup.deliver(setup.controller.commit()); // The new primary lost this one.
                    setup.controller.startHistoryFrom(6);
                    setup.deliver(setup.controller.commit());
                }), Reads.HTTP, List.of("history")),
                Arguments.of("failover that lost unrelayed commits", defineSteps(setup -> {
                    setup.tellRevisionOf(setup.controller.commit());
                    setup.controller.startHistoryFrom(5);
                }), Reads.HTTP, List.of("history")),
                Arguments.of("restore to an older state", defineSteps(setup -> {
                    setup.deliver(setup.controller.commit());
                    setup.deliver(setup.controller.commit());
                    setup.controller.startHistoryFrom(5);
                    setup.tellRevisionOf(setup.controller.commit()); // The first write after the restore.
                }), Reads.HTTP, List.of("history")),
                Arguments.of("quiet network after a rewind", defineSteps(setup -> {
                    setup.deliver(setup.controller.commit());
                    setup.deliver(setup.controller.commit());
                    setup.controller.startHistoryFrom(5);
                    setup.deliver(setup.controller.buildPulse());
                }), Reads.COPY, List.of("history")),
                Arguments.of("snapshot ahead of the relay", defineSteps(setup -> {
                    StateBatch unrelayedBatch = setup.controller.commit();
                    setup.synchronizer.stopAnsweringUntilNextPulseLoads();
                    setup.deliver(setup.controller.buildPulseAt(5));
                    setup.deliver(unrelayedBatch);
                    setup.deliver(setup.controller.buildPulseAt(5));
                }), Reads.COPY, List.of("interruption")),
                Arguments.of("a replacement snapshot also fails its checksum", defineSteps(setup -> {
                    setup.deliver(setup.controller.buildPulseWithWrongChecksum());
                    setup.advanceTime(Duration.ofSeconds(5));
                    setup.deliver(setup.controller.buildPulseWithWrongChecksum());
                }), Reads.HTTP, List.of("checksum", "checksum"))
        );
    }

    private final AtomicLong nanoTime = new AtomicLong();
    private final List<String> loadReasons = new CopyOnWriteArrayList<>();
    private final FakeController controller = new FakeController();
    private MockWebServer controllerHttp;
    private CaseSetup setup;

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
        LoadPause noLoadPause = duration -> {
        };
        NetworkCopySynchronizer synchronizer =
                new NetworkCopySynchronizer(new OkHttpClient(), controllerUrl, NETWORK_ID, "", nanoTime::get, new Random(1), noLoadPause, NetworkCopySynchronizer.REVISION_WAIT_LIMIT);
        synchronizer.start(FakeNatsConnection.withoutRequests().connection());
        setup = new CaseSetup(synchronizer, controller, nanoTime);
        setup.deliver(controller.buildPulse());
        assertEquals(List.of("start"), loadReasons);
        loadReasons.clear();
    }

    @AfterEach
    void stopController() throws IOException {
        controllerHttp.close();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("listDoubtCases")
    void readsGoOverHttpWhileTheCopyIsInDoubt(String description,
                                              Consumer<CaseSetup> steps,
                                              Reads readsAfterSteps,
                                              List<String> expectedLoadReasons) {
        steps.accept(setup);

        if (readsAfterSteps == Reads.HTTP) {
            assertNull(setup.synchronizer.findReadableContents());
        } else {
            assertCopyEqualsTheControllersState();
        }
        setup.advanceTime(Duration.ofSeconds(5));
        setup.deliver(controller.buildPulse());
        assertCopyEqualsTheControllersState();
        assertEquals(expectedLoadReasons, loadReasons);
    }

    // Gives the table's lambdas their type.
    private static Consumer<CaseSetup> defineSteps(Consumer<CaseSetup> steps) {
        return steps;
    }

    private void assertCopyEqualsTheControllersState() {
        NetworkContents controllerContents = NetworkCopy.createFromSnapshot(controller.buildSnapshot(), NETWORK_ID).buildContents();
        NetworkContents copiedContents = setup.synchronizer.findReadableContents();
        assertNotNull(copiedContents);
        assertEquals(JSON.serialize(controllerContents.listServers(null)), JSON.serialize(copiedContents.listServers(null)));
    }

    /**
     * What a case's steps act on.
     */
    record CaseSetup(NetworkCopySynchronizer synchronizer, FakeController controller, AtomicLong nanoTime) {

        void deliver(StateBatch batch) {
            synchronizer.handleBatch(batch);
        }

        void deliver(StatePulse pulse) {
            synchronizer.handlePulse(pulse);
        }

        // As a write response names its revision. The interrupt ends the wait at its first sleep, so the test does
        // not wait the 3 seconds a copy that lacks the revision would wait.
        void tellRevisionOf(StateBatch batch) {
            Thread.currentThread().interrupt();
            synchronizer.awaitEventRevision(new StateRevision(batch.getHistoryId(), batch.getRevision()));
            Thread.interrupted();
        }

        void advanceTime(Duration duration) {
            nanoTime.addAndGet(duration.toNanos());
        }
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
