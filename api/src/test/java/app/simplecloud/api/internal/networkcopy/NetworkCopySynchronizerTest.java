package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.server.ServerImpl;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import build.buf.gen.simplecloud.controller.v2.StateServerMetrics;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

import static app.simplecloud.api.internal.networkcopy.StateRows.createId;
import static app.simplecloud.api.internal.networkcopy.StateRows.encodeId;
import static app.simplecloud.api.internal.networkcopy.StateRows.group;
import static app.simplecloud.api.internal.networkcopy.StateRows.persistentServer;
import static app.simplecloud.api.internal.networkcopy.StateRows.server;
import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.batch;
import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.pulse;
import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.snapshot;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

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
        network.load(snapshot(5).addServerGroups(group(1, "lobby")));

        assertEquals("lobby", network.copy.findReadableContents().findGroup(createId(1)).getName());
        RecordedRequest load = network.takeLoad();
        assertEquals("GET /v0/network-state HTTP/1.1", load.getRequestLine());
        assertEquals("network", load.getHeader("X-Network-ID"));
        assertEquals("secret", load.getHeader("X-Network-Credential"));
        assertEquals("start", load.getHeader("X-SC-State-Load-Reason"));
    }

    @Test
    void aNetworkWithoutCopiesIsNeverLoaded() throws InterruptedException {
        network.receive(pulse(5).setCopyMode(StateCopyMode.STATE_COPY_MODE_OFF));

        assertNull(network.findReadableRevision());
        assertEquals(List.of(), network.takeLoadReasons());
    }

    @Test
    void aCopyInSyncModeFollowsTheNetworkButDoesNotAnswer() throws InterruptedException {
        network.answerNextLoad(snapshot(5).setCopyMode(StateCopyMode.STATE_COPY_MODE_SYNC));
        network.receive(pulse(5).setCopyMode(StateCopyMode.STATE_COPY_MODE_SYNC));
        network.receive(batch(5, 6));
        network.receive(pulse(6).setCopyMode(StateCopyMode.STATE_COPY_MODE_SYNC));
        assertNull(network.findReadableRevision());

        network.receive(pulse(6));

        assertEquals(6, network.findReadableRevision());
        assertEquals(List.of("start"), network.takeLoadReasons());
    }

    @Test
    void theCopyStopsAnsweringWhenCopiesAreSwitchedOff() throws InterruptedException {
        network.load(snapshot(5));

        network.receive(pulse(5).setCopyMode(StateCopyMode.STATE_COPY_MODE_OFF));

        assertNull(network.findReadableRevision());
    }

    @Test
    void aBatchAddsReplacesAndDeletesRows() throws InterruptedException {
        network.load(snapshot(5)
                .addServerGroups(group(1, "lobby"))
                .addServerGroups(group(2, "game"))
                .addPersistentServers(persistentServer(3, "build"))
                .addServers(server(4, 1)));

        network.receive(batch(5, 7)
                .addServerGroups(group(1, "renamed"))
                .addDeletedServerGroupIds(encodeId(createId(2)))
                .addDeletedPersistentServerIds(encodeId(createId(3)))
                .addDeletedServerIds(encodeId(createId(4)))
                .addServers(server(5, 2)));

        NetworkContents contents = network.copy.findReadableContents();
        assertEquals("renamed", contents.findGroup(createId(1)).getName());
        assertNull(contents.findGroup(createId(2)));
        assertEquals(List.of(), contents.listPersistentServers());
        assertNull(contents.findServer(createId(4)));
        assertNotNull(contents.findServer(createId(5)));
        assertEquals(7, network.findReadableRevision());
    }

    @Test
    void aBatchThatTheCopyAlreadyHasIsIgnored() throws InterruptedException {
        network.load(snapshot(5).addServerGroups(group(1, "new")));

        network.receive(batch(4, 5).addServerGroups(group(1, "old")));

        assertEquals("new", network.copy.findReadableContents().findGroup(createId(1)).getName());
    }

    @Test
    void aMissingBatchReloadsTheNetwork() throws InterruptedException {
        network.load(snapshot(5));

        network.receive(batch(6, 7));
        assertNull(network.findReadableRevision());

        network.advance(Duration.ofSeconds(30));
        network.load(snapshot(7));
        assertEquals(7, network.findReadableRevision());
        assertEquals(List.of("start", "gap"), network.takeLoadReasons());
    }

    @Test
    void aPulseAheadOfTheCopyReloadsTheNetworkAtOnce() throws InterruptedException {
        network.load(snapshot(5));
        network.advance(Duration.ofSeconds(30));

        network.load(snapshot(6));

        assertEquals(6, network.findReadableRevision());
        assertEquals(List.of("start", "gap"), network.takeLoadReasons());
    }

    @Test
    void anotherHistoryReloadsTheNetworkEvenAtALowerRevision() throws InterruptedException {
        network.load(snapshot(5));
        network.advance(Duration.ofSeconds(30));
        network.answerNextLoad(snapshot(2).setHistoryId(9));

        network.receive(pulse(2).setHistoryId(9));

        assertEquals(2, network.findReadableRevision());
        assertEquals(List.of("start", "history"), network.takeLoadReasons());
    }

    @Test
    void aBatchOfAnotherHistoryStopsTheCopy() throws InterruptedException {
        network.load(snapshot(5));

        network.receive(batch(5, 6).setHistoryId(9));

        assertNull(network.findReadableRevision());
    }

    @Test
    void anUnreadableBatchReloadsTheNetwork() throws InterruptedException {
        network.load(snapshot(5));

        network.receiveBatch(new byte[]{0});
        assertNull(network.findReadableRevision());

        network.advance(Duration.ofSeconds(30));
        network.load(snapshot(5));
        assertEquals(List.of("start", "unreadable"), network.takeLoadReasons());
    }

    @Test
    void aWrongChecksumReloadsTheNetworkAtMostEvery30Seconds() throws InterruptedException {
        network.load(snapshot(5)
                .addServerGroups(group(1, "lobby").setContentHash(12))
                .addServers(server(2, 1).setContentHash(10)));
        network.receive(pulse(5).setChecksum(12 ^ 10));
        assertEquals(5, network.findReadableRevision());

        network.receive(pulse(5).setChecksum(99));
        assertNull(network.findReadableRevision());
        assertEquals(List.of("start"), network.takeLoadReasons());

        network.advance(Duration.ofSeconds(30));
        network.load(snapshot(5));
        assertEquals(5, network.findReadableRevision());
        assertEquals(List.of("checksum"), network.takeLoadReasons());
    }

    @Test
    void aCopyAheadOfThePulseIsNotComparedWithItsChecksum() throws InterruptedException {
        network.load(snapshot(5).addServerGroups(group(1, "lobby").setContentHash(12)));

        network.receive(pulse(4).setChecksum(99));

        assertEquals(5, network.findReadableRevision());
    }

    @Test
    void aFailedLoadIsRepeatedAfter30Seconds() throws InterruptedException {
        network.controller.enqueue(new MockResponse().setResponseCode(500));
        network.receive(pulse(5));
        network.advance(Duration.ofSeconds(29));
        network.receive(pulse(5));
        assertNull(network.findReadableRevision());
        assertEquals(List.of("start"), network.takeLoadReasons());

        network.advance(Duration.ofSeconds(1));
        network.load(snapshot(5));

        assertEquals(5, network.findReadableRevision());
    }

    @Test
    void theCopyAnswersFor15SecondsAfterAPulse() throws InterruptedException {
        network.load(snapshot(5));

        network.advance(Duration.ofSeconds(15));
        assertEquals(5, network.findReadableRevision());
        network.advance(Duration.ofNanos(1));
        assertNull(network.findReadableRevision());

        network.receive(pulse(5));
        assertEquals(5, network.findReadableRevision());
        assertEquals(List.of("start"), network.takeLoadReasons());
    }

    @Test
    void anInterruptedConnectionStopsTheCopyUntilTheNextPulse() throws InterruptedException {
        network.load(snapshot(5));

        network.natsClient.disconnect();
        assertNull(network.findReadableRevision());
        network.natsClient.reconnect();
        assertNull(network.findReadableRevision());

        network.receive(pulse(5));
        assertEquals(5, network.findReadableRevision());
        assertEquals(List.of("start"), network.takeLoadReasons());
    }

    @Test
    void aPulseReplacesTheMetricsOfAllServers() throws InterruptedException {
        network.load(snapshot(5)
                .addServers(server(1, 1))
                .addServers(server(2, 2))
                .addMetrics(metrics(1, 7)));

        network.receive(pulse(5).addMetrics(metrics(2, 3)));

        List<ServerImpl> servers = network.copy.findReadableContents().listServers();
        assertEquals(List.of(0, 3), servers.stream().map(ServerImpl::getPlayerCount).toList());
    }

    @Test
    void aBatchKeepsTheMetrics() throws InterruptedException {
        network.load(snapshot(5).addServers(server(1, 1)).addMetrics(metrics(1, 7)));

        network.receive(batch(5, 6).addServers(server(1, 1).setState("INGAME")));

        assertEquals(7, network.copy.findReadableContents().findServer(createId(1)).getPlayerCount());
    }

    @Test
    void anUpperCaseNetworkIdWorksLikeInTheController() throws Exception {
        try (SynchronizedNetwork upperCase = new SynchronizedNetwork("NETWORK")) {
            upperCase.load(snapshot(5).addServers(server(1, 1)));

            assertEquals("network", upperCase.copy.findReadableContents().findServer(createId(1)).getNetworkId());
        }
    }

    private static StateServerMetrics metrics(int serverId, int playerCount) {
        return StateServerMetrics.newBuilder()
                .setServerId(encodeId(createId(serverId)))
                .setPlayerCount(playerCount)
                .build();
    }
}
