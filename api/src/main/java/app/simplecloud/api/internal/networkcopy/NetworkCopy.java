package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.web.JSON;
import app.simplecloud.api.web.models.ModelsDeploymentConfig;
import app.simplecloud.api.web.models.ModelsPersistentServerSummary;
import app.simplecloud.api.web.models.ModelsScalingConfig;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import app.simplecloud.api.web.models.ModelsServerSummary;
import app.simplecloud.api.web.models.ModelsSourceConfig;
import app.simplecloud.api.web.models.ModelsWorkflowsConfig;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import build.buf.gen.simplecloud.controller.v2.StateServerMetrics;
import com.google.gson.reflect.TypeToken;
import com.google.protobuf.ByteString;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class NetworkCopy {
    private static final Type PROPERTIES_TYPE = new TypeToken<Map<String, Object>>() {
    }.getType();

    // Go's RFC3339Nano in UTC: only as many fraction digits as needed, and no point for whole seconds.
    private static final DateTimeFormatter TIMESTAMP_FORMAT = new DateTimeFormatterBuilder()
            .appendPattern("uuuu-MM-dd'T'HH:mm:ss")
            .appendFraction(ChronoField.NANO_OF_SECOND, 0, 9, true)
            .appendLiteral('Z')
            .toFormatter()
            .withZone(ZoneOffset.UTC);

    private final String networkId;
    private final long historyId;
    private long revision;
    private final long loadNumber;
    private final Map<String, ServerItem> serverItemsById = new HashMap<>();
    private final Map<String, GroupItem> groupItemsById = new HashMap<>();
    private final Map<String, PersistentServerItem> persistentServerItemsById = new HashMap<>();
    private Map<String, StateServerMetrics> metricsByServerId = new HashMap<>();

    // Player counts change between batches, so build server summaries with each pulse.
    private record ServerItem(StateServer stateServer, Map<String, Object> properties) {
    }

    private record GroupItem(ModelsServerGroupSummary summary, Instant createdAt, long contentHash) {
    }

    private record PersistentServerItem(ModelsPersistentServerSummary summary, Instant createdAt, long contentHash) {
    }

    private NetworkCopy(String networkId, long historyId, long revision, long loadNumber) {
        this.networkId = networkId;
        this.historyId = historyId;
        this.revision = revision;
        this.loadNumber = loadNumber;
    }

    static NetworkCopy createFromSnapshot(NetworkState snapshot, String networkId, long loadNumber) {
        NetworkCopy networkCopy = new NetworkCopy(networkId, snapshot.getHistoryId(), snapshot.getRevision(), loadNumber);
        for (StateServer stateServer : snapshot.getServersList()) {
            networkCopy.putServer(stateServer);
        }
        for (StateServerGroup stateServerGroup : snapshot.getServerGroupsList()) {
            networkCopy.putGroup(stateServerGroup);
        }
        for (StatePersistentServer statePersistentServer : snapshot.getPersistentServersList()) {
            networkCopy.putPersistentServer(statePersistentServer);
        }
        networkCopy.replaceMetrics(snapshot.getMetricsList());
        return networkCopy;
    }

    long historyId() {
        return historyId;
    }

    long revision() {
        return revision;
    }

    long loadNumber() {
        return loadNumber;
    }

    // A parse error can leave a batch partially applied. Discard the copy on failure.
    void applyBatch(StateBatch batch) {
        for (StateServer stateServer : batch.getServersList()) {
            putServer(stateServer);
        }
        for (ByteString id : batch.getDeletedServerIdsList()) {
            serverItemsById.remove(toUuidText(id));
        }
        for (StateServerGroup stateServerGroup : batch.getServerGroupsList()) {
            putGroup(stateServerGroup);
        }
        for (ByteString id : batch.getDeletedServerGroupIdsList()) {
            groupItemsById.remove(toUuidText(id));
        }
        for (StatePersistentServer statePersistentServer : batch.getPersistentServersList()) {
            putPersistentServer(statePersistentServer);
        }
        for (ByteString id : batch.getDeletedPersistentServerIdsList()) {
            persistentServerItemsById.remove(toUuidText(id));
        }
        revision = batch.getRevision();
    }

    long computeChecksum() {
        long checksum = 0;
        for (ServerItem serverItem : serverItemsById.values()) {
            checksum ^= serverItem.stateServer().getContentHash();
        }
        for (GroupItem groupItem : groupItemsById.values()) {
            checksum ^= groupItem.contentHash();
        }
        for (PersistentServerItem persistentServerItem : persistentServerItemsById.values()) {
            checksum ^= persistentServerItem.contentHash();
        }
        return checksum;
    }

    void replaceMetrics(List<StateServerMetrics> metrics) {
        Map<String, StateServerMetrics> newMetricsByServerId = new HashMap<>();
        for (StateServerMetrics serverMetrics : metrics) {
            newMetricsByServerId.put(toUuidText(serverMetrics.getServerId()), serverMetrics);
        }
        metricsByServerId = newMetricsByServerId;
    }

    NetworkContents buildContents() {
        List<ModelsServerSummary> servers = buildServerSummaries();
        List<ModelsServerGroupSummary> groups = buildGroupSummaries();
        Map<String, Integer> playerCounts = countPlayersByPersistentServerId(servers);
        List<ModelsPersistentServerSummary> persistentServers = buildPersistentServerSummaries(playerCounts);
        return new NetworkContents(historyId, revision, loadNumber, servers, groups, persistentServers);
    }

    private List<ModelsServerSummary> buildServerSummaries() {
        List<ModelsServerSummary> servers = new ArrayList<>(serverItemsById.size());
        for (ServerItem item : serverItemsById.values()) {
            servers.add(buildServerSummary(item));
        }
        servers.sort(Comparator.comparing(ModelsServerSummary::getServerGroupId, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparingInt(ModelsServerSummary::getNumericalId)
                .thenComparing(ModelsServerSummary::getServerId));
        return servers;
    }

    private List<ModelsServerGroupSummary> buildGroupSummaries() {
        List<GroupItem> groups = new ArrayList<>(groupItemsById.values());
        groups.sort(Comparator.comparing(GroupItem::createdAt, Comparator.reverseOrder())
                .thenComparing(group -> group.summary().getServerGroupId()));
        return groups.stream().map(GroupItem::summary).toList();
    }

    private List<ModelsPersistentServerSummary> buildPersistentServerSummaries(Map<String, Integer> playerCounts) {
        List<PersistentServerItem> items = new ArrayList<>(persistentServerItemsById.values());
        items.sort(Comparator.comparing(PersistentServerItem::createdAt, Comparator.reverseOrder())
                .thenComparing(item -> item.summary().getPersistentServerId()));

        List<ModelsPersistentServerSummary> servers = new ArrayList<>(items.size());
        for (PersistentServerItem item : items) {
            String id = item.summary().getPersistentServerId();
            servers.add(copySummaryWithPlayerCount(item, playerCounts.getOrDefault(id, 0)));
        }
        return servers;
    }

    private void putServer(StateServer stateServer) {
        String propertiesJson = stateServer.getPropertiesJson().toStringUtf8();
        Map<String, Object> properties = JSON.deserialize(propertiesJson, PROPERTIES_TYPE);
        serverItemsById.put(toUuidText(stateServer.getId()), new ServerItem(stateServer, properties));
    }

    private void putGroup(StateServerGroup stateServerGroup) {
        ModelsServerGroupSummary summary = buildGroupSummary(stateServerGroup);
        Instant createdAt = microsToInstant(stateServerGroup.getCreatedAtMicros());
        GroupItem groupItem = new GroupItem(summary, createdAt, stateServerGroup.getContentHash());
        groupItemsById.put(summary.getServerGroupId(), groupItem);
    }

    private void putPersistentServer(StatePersistentServer statePersistentServer) {
        ModelsPersistentServerSummary summary = buildPersistentServerSummary(statePersistentServer);
        Instant createdAt = microsToInstant(statePersistentServer.getCreatedAtMicros());
        PersistentServerItem persistentServerItem = new PersistentServerItem(summary, createdAt, statePersistentServer.getContentHash());
        persistentServerItemsById.put(summary.getPersistentServerId(), persistentServerItem);
    }

    // The Controller omits statistics and deployment strategy from the group list.
    static ModelsServerGroupSummary buildGroupSummary(StateServerGroup stateServerGroup) {
        ModelsServerGroupSummary summary = new ModelsServerGroupSummary();
        summary.setServerGroupId(toUuidText(stateServerGroup.getId()));
        summary.setName(stateServerGroup.getName());
        summary.setType(stateServerGroup.getType());
        summary.setMinMemory(stateServerGroup.getMinMemory());
        summary.setMaxMemory(stateServerGroup.getMaxMemory());
        summary.setMaxPlayers(stateServerGroup.getMaxPlayers());
        summary.setPriority(stateServerGroup.getPriority());
        summary.setActive(stateServerGroup.getActive());
        summary.setTags(new ArrayList<>(stateServerGroup.getTagsList()));
        summary.setProperties(JSON.deserialize(stateServerGroup.getPropertiesJson().toStringUtf8(), PROPERTIES_TYPE));
        summary.setDeployment(JSON.deserialize(stateServerGroup.getDeploymentJson().toStringUtf8(), ModelsDeploymentConfig.class));
        summary.setScaling(JSON.deserialize(stateServerGroup.getScalingJson().toStringUtf8(), ModelsScalingConfig.class));
        summary.setWorkflows(JSON.deserialize(stateServerGroup.getWorkflowsJson().toStringUtf8(), ModelsWorkflowsConfig.class));
        ByteString blueprintId = stateServerGroup.hasBlueprintId() ? stateServerGroup.getBlueprintId() : null;
        String image = stateServerGroup.hasImage() ? stateServerGroup.getImage() : null;
        summary.setSource(buildSource(stateServerGroup.getSourceType(), blueprintId, image));
        summary.setCreatedAt(formatTimestamp(microsToInstant(stateServerGroup.getCreatedAtMicros())));
        summary.setUpdatedAt(formatTimestamp(microsToInstant(stateServerGroup.getUpdatedAtMicros())));
        return summary;
    }

    static ModelsPersistentServerSummary buildPersistentServerSummary(StatePersistentServer statePersistentServer) {
        ModelsPersistentServerSummary summary = new ModelsPersistentServerSummary();
        summary.setPersistentServerId(toUuidText(statePersistentServer.getId()));
        summary.setName(statePersistentServer.getName());
        summary.setType(statePersistentServer.getType());
        summary.setMinMemory(statePersistentServer.getMinMemory());
        summary.setMaxMemory(statePersistentServer.getMaxMemory());
        summary.setMaxPlayers(statePersistentServer.getMaxPlayers());
        summary.setPriority(statePersistentServer.getPriority());
        summary.setActive(statePersistentServer.getActive());
        summary.setTags(new ArrayList<>(statePersistentServer.getTagsList()));
        summary.setProperties(JSON.deserialize(statePersistentServer.getPropertiesJson().toStringUtf8(), PROPERTIES_TYPE));
        if (statePersistentServer.hasServerhostId()) {
            summary.setServerhostId(toUuidText(statePersistentServer.getServerhostId()));
        }
        summary.setWorkflows(JSON.deserialize(statePersistentServer.getWorkflowsJson().toStringUtf8(), ModelsWorkflowsConfig.class));
        ByteString blueprintId = statePersistentServer.hasBlueprintId() ? statePersistentServer.getBlueprintId() : null;
        String image = statePersistentServer.hasImage() ? statePersistentServer.getImage() : null;
        summary.setSource(buildSource(statePersistentServer.getSourceType(), blueprintId, image));
        summary.setCreatedAt(formatTimestamp(microsToInstant(statePersistentServer.getCreatedAtMicros())));
        summary.setUpdatedAt(formatTimestamp(microsToInstant(statePersistentServer.getUpdatedAtMicros())));
        return summary;
    }

    private static ModelsSourceConfig buildSource(String sourceType, @Nullable ByteString blueprintId, @Nullable String image) {
        ModelsSourceConfig source = new ModelsSourceConfig().type(ModelsSourceConfig.TypeEnum.fromValue(sourceType));
        if (blueprintId != null) {
            source.setBlueprint(toUuidText(blueprintId));
        }
        source.setImage(image);
        return source;
    }

    private ModelsServerSummary buildServerSummary(ServerItem serverItem) {
        StateServer stateServer = serverItem.stateServer();
        String id = toUuidText(stateServer.getId());
        ModelsServerSummary summary = new ModelsServerSummary();
        summary.setServerId(id);
        summary.setNetworkId(networkId);
        if (stateServer.hasServerGroupId()) {
            summary.setServerGroupId(toUuidText(stateServer.getServerGroupId()));
        }
        if (stateServer.hasPersistentServerId()) {
            summary.setPersistentServerId(toUuidText(stateServer.getPersistentServerId()));
        }
        if (stateServer.hasServerhostId()) {
            summary.setServerhostId(toUuidText(stateServer.getServerhostId()));
        }
        summary.setNumericalId(stateServer.getNumericalId());
        if (stateServer.hasIp()) {
            summary.setIp(stateServer.getIp());
        }
        if (stateServer.hasPort()) {
            summary.setPort(Math.toIntExact(stateServer.getPort()));
        }
        summary.setMinMemory(Math.toIntExact(stateServer.getMinMemory()));
        summary.setMaxMemory(Math.toIntExact(stateServer.getMaxMemory()));
        summary.setMaxPlayers(Math.toIntExact(stateServer.getMaxPlayers()));
        summary.setState(ModelsServerSummary.StateEnum.fromValue(stateServer.getState()));
        summary.setProperties(serverItem.properties());
        Instant createdAt = microsToInstant(stateServer.getCreatedAtMicros());
        summary.setCreatedAt(formatTimestamp(createdAt));
        Instant updatedAt = microsToInstant(stateServer.getUpdatedAtMicros());
        summary.setUpdatedAt(formatTimestamp(updatedAt));
        fillMetrics(summary, metricsByServerId.get(id));
        return summary;
    }

    // Without fresh metrics the controller shows zeros and an empty last activity.
    private static void fillMetrics(ModelsServerSummary summary, @Nullable StateServerMetrics serverMetrics) {
        if (serverMetrics == null) {
            summary.setPlayerCount(0);
            summary.setCpuUsage(BigDecimal.ZERO);
            summary.setMemoryUsage(BigDecimal.ZERO);
            summary.setLastActivity("");
            return;
        }
        summary.setPlayerCount(serverMetrics.getPlayerCount());
        summary.setCpuUsage(BigDecimal.valueOf(serverMetrics.getCpuUsage()));
        summary.setMemoryUsage(BigDecimal.valueOf(serverMetrics.getMemoryUsage()));
        if (serverMetrics.hasLastActivityNanos()) {
            Instant lastActivity = nanosToInstant(serverMetrics.getLastActivityNanos());
            summary.setLastActivity(formatTimestamp(lastActivity));
        } else {
            summary.setLastActivity("");
        }
    }

    private static ModelsPersistentServerSummary copySummaryWithPlayerCount(PersistentServerItem persistentServerItem,
                                                                            int playerCount) {
        ModelsPersistentServerSummary summary = ModelCopies.copyDeeply(persistentServerItem.summary());
        summary.setPlayerCount(playerCount);
        return summary;
    }

    private static Map<String, Integer> countPlayersByPersistentServerId(List<ModelsServerSummary> servers) {
        Map<String, Integer> counts = new HashMap<>();
        for (ModelsServerSummary server : servers) {
            String id = server.getPersistentServerId();
            ModelsServerSummary.StateEnum state = server.getState();
            if (id != null && (state == ModelsServerSummary.StateEnum.AVAILABLE || state == ModelsServerSummary.StateEnum.INGAME)) {
                counts.merge(id, server.getPlayerCount(), Integer::sum);
            }
        }
        return counts;
    }

    // Lower-case text, so the order of the texts is the order of the id bytes.
    private static String toUuidText(ByteString id) {
        ByteBuffer bytes = id.asReadOnlyByteBuffer();
        UUID uuid = new UUID(bytes.getLong(), bytes.getLong());
        return uuid.toString();
    }

    private static Instant microsToInstant(long micros) {
        long seconds = Math.floorDiv(micros, 1_000_000L);
        long microsOfSecond = Math.floorMod(micros, 1_000_000L);
        return Instant.ofEpochSecond(seconds, microsOfSecond * 1_000L);
    }

    private static Instant nanosToInstant(long nanos) {
        long seconds = Math.floorDiv(nanos, 1_000_000_000L);
        long nanosOfSecond = Math.floorMod(nanos, 1_000_000_000L);
        return Instant.ofEpochSecond(seconds, nanosOfSecond);
    }

    private static String formatTimestamp(Instant time) {
        return TIMESTAMP_FORMAT.format(time);
    }
}
