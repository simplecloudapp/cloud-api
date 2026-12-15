package app.simplecloud.api.internal.networkstate;

import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StatePulse;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import com.google.protobuf.ByteString;

import java.nio.ByteBuffer;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.UUID;

final class StateFixtures {

    static final String NETWORK_ID = "7a1c3f52-58c2-4f0e-9b8e-2d4c6a1e9f30";
    static final long HISTORY_ID = 42;

    private StateFixtures() {
    }

    static ByteString idBytes(String uuid) {
        UUID id = UUID.fromString(uuid);
        return ByteString.copyFrom(ByteBuffer.allocate(16)
                .putLong(id.getMostSignificantBits())
                .putLong(id.getLeastSignificantBits())
                .array());
    }

    static StateServerGroup.Builder group(String id, String name) {
        return StateServerGroup.newBuilder()
                .setId(idBytes(id))
                .setName(name)
                .setType("SERVER")
                .setMinMemory(512)
                .setMaxMemory(1024)
                .setMaxPlayers(50)
                .setActive(true)
                .setDeploymentStrategy("RANDOM")
                .setSourceType("image")
                .setImage("ghcr.io/example/lobby:1")
                .setPropertiesJson(ByteString.copyFromUtf8("{\"motd\":\"hi\"}"))
                .setDeploymentJson(ByteString.copyFromUtf8("{\"strategy\":\"RANDOM\",\"hosts\":[]}"))
                .setScalingJson(ByteString.copyFromUtf8("{\"min_servers\":1,\"max_servers\":3,\"scaling_mode\":\"SLOTS\"}"))
                .setWorkflowsJson(ByteString.copyFromUtf8("{}"))
                .setCreatedAtMicros(1_700_000_000_000_000L)
                .setUpdatedAtMicros(1_700_000_000_123_400L)
                .setContentHash(name.hashCode());
    }

    static StatePersistentServer.Builder persistentServer(String id, String name) {
        return StatePersistentServer.newBuilder()
                .setId(idBytes(id))
                .setName(name)
                .setType("SERVER")
                .setMinMemory(1024)
                .setMaxMemory(2048)
                .setMaxPlayers(20)
                .setActive(true)
                .setSourceType("image")
                .setImage("ghcr.io/example/survival:1")
                .setPropertiesJson(ByteString.copyFromUtf8("{}"))
                .setWorkflowsJson(ByteString.copyFromUtf8("{}"))
                .setCreatedAtMicros(1_700_000_000_000_000L)
                .setUpdatedAtMicros(1_700_000_000_000_000L)
                .setContentHash(name.hashCode() * 31L);
    }

    static StateServer.Builder server(String id, String groupId, int numericalId) {
        return StateServer.newBuilder()
                .setId(idBytes(id))
                .setServerGroupId(idBytes(groupId))
                .setNumericalId(numericalId)
                .setState("AVAILABLE")
                .setMinMemory(512)
                .setMaxMemory(1024)
                .setMaxPlayers(50)
                .setPropertiesJson(ByteString.copyFromUtf8("{}"))
                .setCreatedAtMicros(1_700_000_000_000_000L + numericalId)
                .setUpdatedAtMicros(1_700_000_000_000_000L + numericalId)
                .setContentHash(id.hashCode());
    }

    static NetworkState.Builder snapshot(long revision) {
        return NetworkState.newBuilder().setHistoryId(HISTORY_ID).setRevision(revision);
    }

    static StateBatch.Builder batch(long baseRevision, long revision) {
        return StateBatch.newBuilder().setHistoryId(HISTORY_ID).setBaseRevision(baseRevision).setRevision(revision);
    }

    static StatePulse.Builder pulse(StateCopyMode mode, long revision) {
        return StatePulse.newBuilder().setHistoryId(HISTORY_ID).setRevision(revision).setCopyMode(mode);
    }

    static final class TestClock implements InstantSource {
        private Instant now = Instant.parse("2026-12-16T12:00:00Z");

        @Override
        public Instant instant() {
            return now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }
    }
}
