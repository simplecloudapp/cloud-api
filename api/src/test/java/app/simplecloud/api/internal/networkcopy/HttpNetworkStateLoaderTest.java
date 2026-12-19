package app.simplecloud.api.internal.networkcopy;

import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okio.Buffer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

import static app.simplecloud.api.internal.networkcopy.TestStates.id;
import static app.simplecloud.api.internal.networkcopy.TestStates.server;
import static app.simplecloud.api.internal.networkcopy.TestStates.snapshot;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HttpNetworkStateLoaderTest {

    private static final String NETWORK_ID = id(100);
    private static final String NETWORK_SECRET = "network-secret";

    private MockWebServer controller;
    private HttpNetworkStateLoader loader;

    @BeforeEach
    void startController() throws IOException {
        controller = new MockWebServer();
        controller.start();
        loader = new HttpNetworkStateLoader(
                new OkHttpClient(), controller.url("/").toString(), NETWORK_ID, NETWORK_SECRET);
    }

    @AfterEach
    void stopController() throws IOException {
        controller.close();
    }

    @Test
    void asksWithTheNetworkCredentialAndTheReasonAndReadsTheSnapshot() throws Exception {
        byte[] body = snapshot(StateCopyMode.STATE_COPY_MODE_SYNC, 9).addServers(server(id(1))).build().toByteArray();
        controller.enqueue(new MockResponse()
                .setHeader("Content-Type", "application/x-protobuf")
                .setBody(new Buffer().write(body)));

        Optional<Snapshot> snapshot = loader.load(LoadReason.CHECKSUM);

        assertEquals(CopyMode.SYNC, snapshot.orElseThrow().mode());
        assertEquals(new StateRevision(TestStates.HISTORY, 9), snapshot.orElseThrow().revision());
        assertEquals(List.of(id(1)), snapshot.orElseThrow().servers().stream().map(ServerItem::id).toList());
        RecordedRequest request = controller.takeRequest();
        assertEquals("GET", request.getMethod());
        assertEquals("/v0/network-state", request.getPath());
        assertEquals("application/x-protobuf", request.getHeader("Accept"));
        assertEquals(NETWORK_ID, request.getHeader("X-Network-ID"));
        assertEquals(NETWORK_SECRET, request.getHeader("X-Network-Credential"));
        assertEquals("checksum", request.getHeader("X-SC-State-Load-Reason"));
    }

    @Test
    void readsNoContentAsCopiesOff() throws Exception {
        controller.enqueue(new MockResponse().setResponseCode(204));

        assertTrue(loader.load(LoadReason.START).isEmpty());
    }

    @Test
    void readsAForbiddenAnswerAsARefusal() {
        controller.enqueue(new MockResponse().setResponseCode(403));

        assertThrows(LoadRefusedException.class, () -> loader.load(LoadReason.START));
    }

    @Test
    void readsASnapshotWithoutSyncOrAnswerModeAsUnreadable() {
        List<StateCopyMode> modesWithoutCopy =
                List.of(StateCopyMode.STATE_COPY_MODE_UNSPECIFIED, StateCopyMode.STATE_COPY_MODE_OFF);
        for (StateCopyMode mode : modesWithoutCopy) {
            controller.enqueue(new MockResponse().setBody(new Buffer().write(snapshot(mode, 1).build().toByteArray())));

            assertThrows(UnreadableStateException.class, () -> loader.load(LoadReason.START));
        }
    }
}
