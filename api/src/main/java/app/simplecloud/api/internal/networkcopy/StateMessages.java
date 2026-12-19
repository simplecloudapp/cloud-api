package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.SourceType;
import app.simplecloud.api.server.ServerState;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StatePulse;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import build.buf.gen.simplecloud.controller.v2.StateServerMetrics;
import com.google.protobuf.ByteString;
import com.google.protobuf.InvalidProtocolBufferException;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Reads the Controller's protobuf state messages into the copy's own types, so that the wire format stays here.
 * A message that breaks the protocol is unreadable.
 */
final class StateMessages {

    private StateMessages() {
    }

    static Batch readBatch(byte[] data) throws UnreadableStateException {
        StateBatch batch;
        try {
            batch = StateBatch.parseFrom(data);
        } catch (InvalidProtocolBufferException e) {
            throw new UnreadableStateException("Malformed state batch", e);
        }
        return new Batch(
                new StateRevision(batch.getHistoryId(), batch.getRevision()),
                batch.getBaseRevision(),
                readServers(batch.getServersList()),
                readIds(batch.getDeletedServerIdsList()),
                readGroups(batch.getServerGroupsList()),
                readIds(batch.getDeletedServerGroupIdsList()),
                readPersistentServers(batch.getPersistentServersList()),
                readIds(batch.getDeletedPersistentServerIdsList())
        );
    }

    static Pulse readPulse(byte[] data) throws UnreadableStateException {
        StatePulse pulse;
        try {
            pulse = StatePulse.parseFrom(data);
        } catch (InvalidProtocolBufferException e) {
            throw new UnreadableStateException("Malformed state pulse", e);
        }
        return new Pulse(
                new StateRevision(pulse.getHistoryId(), pulse.getRevision()),
                readPulseMode(pulse.getCopyMode()),
                readMetrics(pulse.getMetricsList()),
                pulse.hasChecksum() ? OptionalLong.of(pulse.getChecksum()) : OptionalLong.empty()
        );
    }

    static Snapshot readSnapshot(byte[] data) throws UnreadableStateException {
        NetworkState state;
        try {
            state = NetworkState.parseFrom(data);
        } catch (InvalidProtocolBufferException e) {
            throw new UnreadableStateException("Malformed network state", e);
        }
        return new Snapshot(
                readSnapshotMode(state.getCopyMode()),
                new StateRevision(state.getHistoryId(), state.getRevision()),
                readServers(state.getServersList()),
                readGroups(state.getServerGroupsList()),
                readPersistentServers(state.getPersistentServersList()),
                readMetrics(state.getMetricsList())
        );
    }

    /**
     * Reads an unspecified mode as off, as the protocol says, and a mode this version does not know as off too.
     */
    private static CopyMode readPulseMode(StateCopyMode mode) {
        return switch (mode) {
            case STATE_COPY_MODE_SYNC -> CopyMode.SYNC;
            case STATE_COPY_MODE_ANSWER -> CopyMode.ANSWER;
            default -> CopyMode.OFF;
        };
    }

    /**
     * A snapshot exists only in sync and answer mode; the Controller answers with no content when copies are off.
     */
    private static CopyMode readSnapshotMode(StateCopyMode mode) throws UnreadableStateException {
        return switch (mode) {
            case STATE_COPY_MODE_SYNC -> CopyMode.SYNC;
            case STATE_COPY_MODE_ANSWER -> CopyMode.ANSWER;
            default -> throw new UnreadableStateException("A network state snapshot carries the copy mode " + mode);
        };
    }

    private static List<ServerItem> readServers(List<StateServer> servers) throws UnreadableStateException {
        List<ServerItem> items = new ArrayList<>(servers.size());
        for (StateServer server : servers) {
            items.add(readServer(server));
        }
        return items;
    }

    private static ServerItem readServer(StateServer server) throws UnreadableStateException {
        return new ServerItem(
                readId(server.getId()),
                server.hasServerGroupId() ? readId(server.getServerGroupId()) : null,
                server.hasPersistentServerId() ? readId(server.getPersistentServerId()) : null,
                server.hasServerhostId() ? readId(server.getServerhostId()) : null,
                server.getNumericalId(),
                readServerState(server.getState()),
                server.hasIp() ? server.getIp() : null,
                server.hasPort() ? readInt(server.getPort(), "port") : null,
                readInt(server.getMinMemory(), "min memory"),
                readInt(server.getMaxMemory(), "max memory"),
                readInt(server.getMaxPlayers(), "max players"),
                StateJson.readProperties(server.getPropertiesJson()),
                server.getCreatedAtMicros(),
                StateTimestamps.formatMicros(server.getCreatedAtMicros()),
                server.getUpdatedAtMicros(),
                StateTimestamps.formatMicros(server.getUpdatedAtMicros()),
                server.getContentHash()
        );
    }

    private static List<GroupItem> readGroups(List<StateServerGroup> groups) throws UnreadableStateException {
        List<GroupItem> items = new ArrayList<>(groups.size());
        for (StateServerGroup group : groups) {
            items.add(readGroup(group));
        }
        return items;
    }

    /**
     * The deployment strategy comes from the deployment JSON, as in the HTTP API's group summary.
     */
    private static GroupItem readGroup(StateServerGroup group) throws UnreadableStateException {
        return new GroupItem(
                readId(group.getId()),
                group.getName(),
                readServerType(group.getType()),
                group.getMinMemory(),
                group.getMaxMemory(),
                group.getMaxPlayers(),
                group.getPriority(),
                group.getActive(),
                List.copyOf(group.getTagsList()),
                readSource(group.getSourceType(), group.hasBlueprintId() ? group.getBlueprintId() : null,
                        group.hasImage() ? group.getImage() : null),
                StateJson.readProperties(group.getPropertiesJson()),
                StateJson.readDeployment(group.getDeploymentJson()),
                StateJson.readScaling(group.getScalingJson()),
                StateJson.readWorkflows(group.getWorkflowsJson()),
                group.getCreatedAtMicros(),
                StateTimestamps.formatMicros(group.getCreatedAtMicros()),
                StateTimestamps.formatMicros(group.getUpdatedAtMicros()),
                group.getContentHash()
        );
    }

    private static List<PersistentServerItem> readPersistentServers(List<StatePersistentServer> persistentServers)
            throws UnreadableStateException {
        List<PersistentServerItem> items = new ArrayList<>(persistentServers.size());
        for (StatePersistentServer persistentServer : persistentServers) {
            items.add(readPersistentServer(persistentServer));
        }
        return items;
    }

    private static PersistentServerItem readPersistentServer(StatePersistentServer persistentServer)
            throws UnreadableStateException {
        return new PersistentServerItem(
                readId(persistentServer.getId()),
                persistentServer.getName(),
                readServerType(persistentServer.getType()),
                persistentServer.getMinMemory(),
                persistentServer.getMaxMemory(),
                persistentServer.getMaxPlayers(),
                persistentServer.getPriority(),
                persistentServer.getActive(),
                List.copyOf(persistentServer.getTagsList()),
                persistentServer.hasServerhostId() ? readId(persistentServer.getServerhostId()) : null,
                readSource(persistentServer.getSourceType(),
                        persistentServer.hasBlueprintId() ? persistentServer.getBlueprintId() : null,
                        persistentServer.hasImage() ? persistentServer.getImage() : null),
                StateJson.readProperties(persistentServer.getPropertiesJson()),
                StateJson.readWorkflows(persistentServer.getWorkflowsJson()),
                persistentServer.getCreatedAtMicros(),
                StateTimestamps.formatMicros(persistentServer.getCreatedAtMicros()),
                StateTimestamps.formatMicros(persistentServer.getUpdatedAtMicros()),
                persistentServer.getContentHash()
        );
    }

    private static List<ServerMetrics> readMetrics(List<StateServerMetrics> metrics) throws UnreadableStateException {
        List<ServerMetrics> items = new ArrayList<>(metrics.size());
        for (StateServerMetrics serverMetrics : metrics) {
            items.add(readServerMetrics(serverMetrics));
        }
        return items;
    }

    /**
     * The player count is unsigned on the wire. A count beyond {@code Integer.MAX_VALUE} reads as that value.
     */
    private static ServerMetrics readServerMetrics(StateServerMetrics metrics) throws UnreadableStateException {
        long playerCount = Integer.toUnsignedLong(metrics.getPlayerCount());
        return new ServerMetrics(
                readId(metrics.getServerId()),
                (int) Math.min(playerCount, Integer.MAX_VALUE),
                metrics.getCpuUsage(),
                metrics.getMemoryUsage(),
                metrics.hasLastActivityNanos() ? StateTimestamps.formatNanos(metrics.getLastActivityNanos()) : ""
        );
    }

    /**
     * Like the HTTP path, ignores a source type this version of the Cloud API does not know.
     */
    private static SourceConfig readSource(String sourceType, @Nullable ByteString blueprintId, @Nullable String image)
            throws UnreadableStateException {
        SourceConfig source = new SourceConfig();
        try {
            source.setType(SourceType.valueOf(sourceType.toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException unknown) {
            source.setType(null);
        }
        source.setBlueprint(blueprintId == null ? null : readId(blueprintId));
        source.setImage(image);
        return source;
    }

    private static ServerState readServerState(String state) throws UnreadableStateException {
        try {
            ServerState serverState = ServerState.valueOf(state);
            if (serverState != ServerState.UNKNOWN_STATE) {
                return serverState;
            }
        } catch (IllegalArgumentException unknown) {
            // Reported below.
        }
        throw new UnreadableStateException("Unknown server state " + state);
    }

    private static GroupServerType readServerType(String type) throws UnreadableStateException {
        try {
            GroupServerType serverType = GroupServerType.valueOf(type);
            if (serverType != GroupServerType.UNKNOWN_SERVER) {
                return serverType;
            }
        } catch (IllegalArgumentException unknown) {
            // Reported below.
        }
        throw new UnreadableStateException("Unknown server type " + type);
    }

    private static List<String> readIds(List<ByteString> ids) throws UnreadableStateException {
        List<String> readIds = new ArrayList<>(ids.size());
        for (ByteString id : ids) {
            readIds.add(readId(id));
        }
        return readIds;
    }

    /**
     * Reads a 16-byte UUID in the lower-case form in which the HTTP API returns ids.
     */
    private static String readId(ByteString id) throws UnreadableStateException {
        if (id.size() != 16) {
            throw new UnreadableStateException("An id has " + id.size() + " bytes instead of 16");
        }
        ByteBuffer bytes = id.asReadOnlyByteBuffer();
        return new UUID(bytes.getLong(), bytes.getLong()).toString();
    }

    private static int readInt(long value, String what) throws UnreadableStateException {
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw new UnreadableStateException("The " + what + " " + value + " does not fit an int");
        }
        return (int) value;
    }
}
