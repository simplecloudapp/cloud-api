package app.simplecloud.api.internal.networkcopy;

import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StatePulse;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import com.google.protobuf.ByteString;

import java.nio.ByteBuffer;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/**
 * Builds the controller's network state messages for tests. The pulse and the batch are in history 1.
 */
public final class StateMessages {

    private StateMessages() {
    }

    /**
     * The 16 bytes the controller sends for a UUID.
     */
    public static ByteString toUuidBytes(String id) {
        UUID uuid = UUID.fromString(id);
        ByteBuffer bytes = ByteBuffer.allocate(16);
        bytes.putLong(uuid.getMostSignificantBits());
        bytes.putLong(uuid.getLeastSignificantBits());
        return ByteString.copyFrom(bytes.array());
    }

    public static StatePulse buildPulseAtRevision5() {
        return StatePulse.newBuilder()
                .setHistoryId(1)
                .setRevision(5)
                .setCopyMode(StateCopyMode.STATE_COPY_MODE_ANSWER)
                .build();
    }

    public static StateBatch buildBatchToRevision6() {
        return StateBatch.newBuilder()
                .setHistoryId(1)
                .setBaseRevision(5)
                .setRevision(6)
                .build();
    }

    /**
     * A group from an image, with {@code createdAt} in the form 2026-11-17T09:00:00Z.
     */
    public static StateServerGroup buildStateServerGroup(String id, String name, String createdAt) {
        return StateServerGroup.newBuilder()
                .setId(toUuidBytes(id))
                .setName(name)
                .setType("SERVER")
                .setSourceType("image")
                .setPropertiesJson(ByteString.copyFromUtf8("{}"))
                .setCreatedAtMicros(toMicros(createdAt))
                .setUpdatedAtMicros(toMicros(createdAt))
                .build();
    }

    /**
     * A persistent server from an image, with {@code createdAt} in the form 2026-11-17T09:00:00Z.
     */
    public static StatePersistentServer buildStatePersistentServer(String id, String name, String createdAt) {
        return StatePersistentServer.newBuilder()
                .setId(toUuidBytes(id))
                .setName(name)
                .setType("SERVER")
                .setSourceType("image")
                .setPropertiesJson(ByteString.copyFromUtf8("{}"))
                .setCreatedAtMicros(toMicros(createdAt))
                .setUpdatedAtMicros(toMicros(createdAt))
                .build();
    }

    private static long toMicros(String time) {
        return ChronoUnit.MICROS.between(Instant.EPOCH, Instant.parse(time));
    }
}
