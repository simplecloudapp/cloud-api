package app.simplecloud.api.internal.networkcopy;

import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StatePulse;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import build.buf.gen.simplecloud.controller.v2.StateServerMetrics;
import com.google.protobuf.ByteString;

import java.nio.ByteBuffer;
import java.util.UUID;

/**
 * Builds the Controller's state messages for tests, in history {@link #HISTORY} and with plausible defaults. Every
 * item has the content hash 0 unless a test sets one, so the checksum of such a copy is 0.
 */
public final class TestStates {

    public static final long HISTORY = 41L;
    public static final long OTHER_HISTORY = 42L;
    // 2026-01-01T00:00:00Z
    public static final long CREATED_AT_MICROS = 1_767_225_600_000_000L;

    private TestStates() {
    }

    /**
     * @return a UUID that is easy to tell apart in test output, such as {@code 00000000-0000-4000-8000-000000000007}
     */
    public static String id(int number) {
        return String.format("00000000-0000-4000-8000-%012d", number);
    }

    public static StateServer.Builder server(String id) {
        return StateServer.newBuilder()
                .setId(uuid(id))
                .setNumericalId(1)
                .setState("AVAILABLE")
                .setMinMemory(512)
                .setMaxMemory(1024)
                .setMaxPlayers(20)
                .setPropertiesJson(json("{}"))
                .setCreatedAtMicros(CREATED_AT_MICROS)
                .setUpdatedAtMicros(CREATED_AT_MICROS);
    }

    public static StateServerGroup.Builder group(String id, String name) {
        return StateServerGroup.newBuilder()
                .setId(uuid(id))
                .setName(name)
                .setType("SERVER")
                .setMinMemory(512)
                .setMaxMemory(1024)
                .setMaxPlayers(20)
                .setActive(true)
                .setSourceType("image")
                .setImage("paper:1.21")
                .setPropertiesJson(json("{}"))
                .setCreatedAtMicros(CREATED_AT_MICROS)
                .setUpdatedAtMicros(CREATED_AT_MICROS);
    }

    public static StatePersistentServer.Builder persistentServer(String id, String name) {
        return StatePersistentServer.newBuilder()
                .setId(uuid(id))
                .setName(name)
                .setType("SERVER")
                .setMinMemory(512)
                .setMaxMemory(1024)
                .setMaxPlayers(20)
                .setActive(true)
                .setSourceType("image")
                .setImage("paper:1.21")
                .setPropertiesJson(json("{}"))
                .setCreatedAtMicros(CREATED_AT_MICROS)
                .setUpdatedAtMicros(CREATED_AT_MICROS);
    }

    public static StateServerMetrics.Builder metrics(String serverId, int playerCount) {
        return StateServerMetrics.newBuilder()
                .setServerId(uuid(serverId))
                .setPlayerCount(playerCount);
    }

    public static NetworkState.Builder snapshot(StateCopyMode mode, long revisionNumber) {
        return NetworkState.newBuilder()
                .setCopyMode(mode)
                .setHistoryId(HISTORY)
                .setRevision(revisionNumber);
    }

    public static StateBatch.Builder batch(long baseRevisionNumber, long revisionNumber) {
        return StateBatch.newBuilder()
                .setHistoryId(HISTORY)
                .setBaseRevision(baseRevisionNumber)
                .setRevision(revisionNumber);
    }

    /**
     * A pulse whose checksum matches a copy whose items all have the content hash 0.
     */
    public static StatePulse.Builder pulse(StateCopyMode mode, long revisionNumber) {
        return StatePulse.newBuilder()
                .setHistoryId(HISTORY)
                .setRevision(revisionNumber)
                .setCopyMode(mode)
                .setChecksum(0);
    }

    public static ByteString uuid(String id) {
        UUID uuid = UUID.fromString(id);
        ByteBuffer bytes = ByteBuffer.allocate(16)
                .putLong(uuid.getMostSignificantBits())
                .putLong(uuid.getLeastSignificantBits());
        return ByteString.copyFrom(bytes.array());
    }

    public static ByteString json(String json) {
        return ByteString.copyFromUtf8(json);
    }
}
