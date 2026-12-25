package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.server.ServerImpl;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import build.buf.gen.simplecloud.controller.v2.StateServerMetrics;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.Collection;
import java.util.List;

import static app.simplecloud.api.internal.networkcopy.StateRows.createId;
import static app.simplecloud.api.internal.networkcopy.StateRows.encodeId;
import static app.simplecloud.api.internal.networkcopy.StateRows.createGroup;
import static app.simplecloud.api.internal.networkcopy.StateRows.createPersistentServer;
import static app.simplecloud.api.internal.networkcopy.StateRows.createServer;
import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.createBatch;
import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.createPulse;
import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.createSnapshot;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkCopySynchronizerTest {

    private SynchronizedNetwork network;

    @BeforeEach
    void start() throws IOException {
        network = new SynchronizedNetwork();
    }

    @AfterEach
    void stop() throws IOException {
        network.close();
    }

    @Test
    void theFirstPulseLoadsTheNetworkWithItsCredential() throws InterruptedException {
        network.load(createSnapshot(5).addServerGroups(createGroup(1, "lobby")));

        assertEquals("lobby", network.copy.findReadableContents().findGroup(createId(1)).getName());
        RecordedRequest load = network.takeLoad();
        assertEquals("GET /v0/network-state HTTP/1.1", load.getRequestLine());
        assertEquals("network", load.getHeader("X-Network-ID"));
        assertEquals("secret", load.getHeader("X-Network-Credential"));
        assertEquals("start", load.getHeader("X-SC-State-Load-Reason"));
    }

    @Test
    void aNetworkWithoutCopiesIsNeverLoaded() throws InterruptedException {
        network.receive(createPulse(5).setCopyMode(StateCopyMode.STATE_COPY_MODE_OFF));

        assertNull(network.findReadableRevision());
        assertEquals(List.of(), network.takeLoadReasons());
    }

    @Test
    void aCopyInSyncModeFollowsTheNetworkButDoesNotAnswer() throws InterruptedException {
        network.answerNextLoad(createSnapshot(5).setCopyMode(StateCopyMode.STATE_COPY_MODE_SYNC));
        network.receive(createPulse(5).setCopyMode(StateCopyMode.STATE_COPY_MODE_SYNC));
        network.receive(createBatch(5, 6));
        network.receive(createPulse(6).setCopyMode(StateCopyMode.STATE_COPY_MODE_SYNC));
        assertNull(network.findReadableRevision());

        network.receive(createPulse(6));

        assertEquals(6, network.findReadableRevision());
        assertEquals(List.of("start"), network.takeLoadReasons());
    }

    @Test
    void theCopyStopsAnsweringWhenCopiesAreSwitchedOff() throws InterruptedException {
        network.load(createSnapshot(5));

        network.receive(createPulse(5).setCopyMode(StateCopyMode.STATE_COPY_MODE_OFF));

        assertNull(network.findReadableRevision());
    }

    @Test
    void aBatchAddsReplacesAndDeletesRows() throws InterruptedException {
        network.load(createSnapshot(5)
                .addServerGroups(createGroup(1, "lobby"))
                .addServerGroups(createGroup(2, "game"))
                .addPersistentServers(createPersistentServer(3, "build"))
                .addServers(createServer(4, 1)));

        network.receive(createBatch(5, 7)
                .addServerGroups(createGroup(1, "renamed"))
                .addDeletedServerGroupIds(encodeId(createId(2)))
                .addDeletedPersistentServerIds(encodeId(createId(3)))
                .addDeletedServerIds(encodeId(createId(4)))
                .addServers(createServer(5, 2)));

        NetworkContents contents = network.copy.findReadableContents();
        assertEquals("renamed", contents.findGroup(createId(1)).getName());
        assertNull(contents.findGroup(createId(2)));
        assertTrue(contents.getPersistentServers().isEmpty());
        assertNull(contents.findServer(createId(4)));
        assertNotNull(contents.findServer(createId(5)));
        assertEquals(7, network.findReadableRevision());
    }

    @Test
    void aBatchThatTheCopyAlreadyHasIsIgnored() throws InterruptedException {
        network.load(createSnapshot(5).addServerGroups(createGroup(1, "new")));

        network.receive(createBatch(4, 5).addServerGroups(createGroup(1, "old")));

        assertEquals("new", network.copy.findReadableContents().findGroup(createId(1)).getName());
    }

    @Test
    void aMissingBatchReloadsTheNetwork() throws InterruptedException {
        network.load(createSnapshot(5));

        network.receive(createBatch(6, 7));
        assertNull(network.findReadableRevision());

        network.advance(Duration.ofSeconds(30));
        network.load(createSnapshot(7));
        assertEquals(7, network.findReadableRevision());
        assertEquals(List.of("start", "gap"), network.takeLoadReasons());
    }

    @Test
    void aPulseAheadOfTheCopyReloadsTheNetworkAtOnce() throws InterruptedException {
        network.load(createSnapshot(5));
        network.advance(Duration.ofSeconds(30));
        network.answerNextLoad(createSnapshot(6));

        network.receive(createPulse(6));

        assertEquals(6, network.findReadableRevision());
        assertEquals(List.of("start", "gap"), network.takeLoadReasons());
    }

    @Test
    void anotherHistoryReloadsTheNetworkEvenAtALowerRevision() throws InterruptedException {
        network.load(createSnapshot(5));
        network.advance(Duration.ofSeconds(30));
        network.answerNextLoad(createSnapshot(2).setHistoryId(9));

        network.receive(createPulse(2).setHistoryId(9));

        assertEquals(2, network.findReadableRevision());
        assertEquals(List.of("start", "history"), network.takeLoadReasons());
    }

    @Test
    void aBatchOfAnotherHistoryStopsTheCopy() throws InterruptedException {
        network.load(createSnapshot(5));

        network.receive(createBatch(5, 6).setHistoryId(9));

        assertNull(network.findReadableRevision());
    }

    @Test
    void anUnreadableBatchReloadsTheNetwork() throws InterruptedException {
        network.load(createSnapshot(5));

        network.receiveBatch(new byte[]{0});
        assertNull(network.findReadableRevision());

        network.advance(Duration.ofSeconds(30));
        network.load(createSnapshot(5));
        assertEquals(List.of("start", "unreadable"), network.takeLoadReasons());
    }

    @Test
    void aWrongChecksumReloadsTheNetworkAtMostEvery30Seconds() throws InterruptedException {
        network.load(createSnapshot(5)
                .addServerGroups(createGroup(1, "lobby").setContentHash(12))
                .addServers(createServer(2, 1).setContentHash(10))
                .addPersistentServers(createPersistentServer(3, "build").setContentHash(7)));
        network.receive(createPulse(5).setChecksum(12 ^ 10 ^ 7));
        assertEquals(5, network.findReadableRevision());

        network.receive(createBatch(5, 6).addServerGroups(createGroup(1, "lobby").setContentHash(13)));
        network.receive(createPulse(6).setChecksum(13 ^ 10 ^ 7));
        assertEquals(6, network.findReadableRevision());

        network.receive(createPulse(6).setChecksum(99));
        assertNull(network.findReadableRevision());
        assertEquals(List.of("start"), network.takeLoadReasons());

        network.advance(Duration.ofSeconds(30));
        network.load(createSnapshot(5));
        assertEquals(5, network.findReadableRevision());
        assertEquals(List.of("checksum"), network.takeLoadReasons());
    }

    @Test
    void aCopyAheadOfThePulseIsNotComparedWithItsChecksum() throws InterruptedException {
        network.load(createSnapshot(5).addServerGroups(createGroup(1, "lobby").setContentHash(12)));

        network.receive(createPulse(4).setChecksum(99));

        assertEquals(5, network.findReadableRevision());
    }

    @Test
    void aFailedLoadIsRepeatedAfter30Seconds() throws InterruptedException {
        network.controller.enqueue(new MockResponse().setResponseCode(500));
        network.receive(createPulse(5));
        network.advance(Duration.ofSeconds(29));
        network.receive(createPulse(5));
        assertNull(network.findReadableRevision());
        assertEquals(List.of("start"), network.takeLoadReasons());

        network.advance(Duration.ofSeconds(1));
        network.load(createSnapshot(5));

        assertEquals(5, network.findReadableRevision());
    }

    @Test
    void theCopyAnswersFor15SecondsAfterAPulse() throws InterruptedException {
        network.load(createSnapshot(5));

        network.advance(Duration.ofSeconds(15));
        assertEquals(5, network.findReadableRevision());
        network.advance(Duration.ofNanos(1));
        assertNull(network.findReadableRevision());

        network.receive(createPulse(5));
        assertEquals(5, network.findReadableRevision());
        assertEquals(List.of("start"), network.takeLoadReasons());
    }

    @Test
    void anInterruptedConnectionStopsTheCopyUntilTheNextPulse() throws InterruptedException {
        network.load(createSnapshot(5));

        network.natsClient.disconnect();
        assertNull(network.findReadableRevision());
        network.natsClient.reconnect();
        assertNull(network.findReadableRevision());

        network.receive(createPulse(5));
        assertEquals(5, network.findReadableRevision());
        assertEquals(List.of("start"), network.takeLoadReasons());
    }

    @Test
    void aConnectionLostDuringTheLoadNeedsAnotherPulse() throws InterruptedException {
        network.controller.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                network.natsClient.reconnect();
                return SynchronizedNetwork.createResponse(createSnapshot(5));
            }
        });

        network.receive(createPulse(5));
        assertNull(network.findReadableRevision());

        network.receive(createPulse(5));
        assertEquals(5, network.findReadableRevision());
        assertEquals(List.of("start"), network.takeLoadReasons());
    }

    @Test
    void aPulseReplacesTheMetricsOfAllServers() throws InterruptedException {
        network.load(createSnapshot(5)
                .addServers(createServer(1, 1))
                .addServers(createServer(2, 2))
                .addMetrics(createMetrics(1, 7)));

        network.receive(createPulse(5).addMetrics(createMetrics(2, 3)));

        Collection<ServerImpl> servers = network.copy.findReadableContents().getServers();
        assertEquals(List.of(0, 3), servers.stream().map(ServerImpl::getPlayerCount).toList());
    }

    @Test
    void aBatchKeepsTheMetrics() throws InterruptedException {
        network.load(createSnapshot(5).addServers(createServer(1, 1)).addMetrics(createMetrics(1, 7)));

        network.receive(createBatch(5, 6).addServers(createServer(1, 1).setState("INGAME")));

        assertEquals(7, network.copy.findReadableContents().findServer(createId(1)).getPlayerCount());
    }

    @Test
    void anUpperCaseNetworkIdWorksLikeInTheController() throws Exception {
        try (SynchronizedNetwork upperCase = new SynchronizedNetwork("NETWORK")) {
            upperCase.load(createSnapshot(5).addServers(createServer(1, 1)));

            assertEquals("network", upperCase.copy.findReadableContents().findServer(createId(1)).getNetworkId());
        }
    }

    private static StateServerMetrics createMetrics(int serverId, int playerCount) {
        return StateServerMetrics.newBuilder()
                .setServerId(encodeId(createId(serverId)))
                .setPlayerCount(playerCount)
                .build();
    }
}
