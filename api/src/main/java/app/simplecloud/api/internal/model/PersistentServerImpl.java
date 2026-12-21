package app.simplecloud.api.internal.model;

import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.WorkflowsConfig;
import app.simplecloud.api.persistentserver.PersistentServer;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

import static app.simplecloud.api.internal.model.ServerSettings.require;

public final class PersistentServerImpl implements PersistentServer {
    private final String id;
    private final ServerSettings settings;
    private final @Nullable String serverhostId;
    private final int playerCount;

    public PersistentServerImpl(String id, ServerSettings settings, @Nullable String serverhostId, int playerCount) {
        this.id = id;
        this.settings = settings;
        this.serverhostId = serverhostId;
        this.playerCount = Math.max(playerCount, 0);
    }

    @Override
    public String getPersistentServerId() {
        return require(id, "Persistent server ID");
    }

    @Override
    public String getName() {
        return require(settings.name(), "Persistent server name");
    }

    @Override
    public GroupServerType getType() {
        return settings.requireType("Persistent server");
    }

    @Override
    public @Nullable Integer getMinMemory() {
        return settings.minMemory();
    }

    @Override
    public @Nullable Integer getMaxMemory() {
        return settings.maxMemory();
    }

    @Override
    public @Nullable Integer getMaxPlayers() {
        return settings.maxPlayers();
    }

    @Override
    public @Nullable Boolean isActive() {
        return settings.active();
    }

    @Override
    public @Nullable Integer getPriority() {
        return settings.priority();
    }

    @Override
    public @Nullable List<String> getTags() {
        return settings.tags();
    }

    @Override
    public @Nullable Map<String, Object> getProperties() {
        return settings.properties();
    }

    @Override
    public @Nullable String getServerhostId() {
        return serverhostId;
    }

    @Override
    public int getPlayerCount() {
        return playerCount;
    }

    @Override
    public @Nullable SourceConfig getSource() {
        return settings.configs().getSource();
    }

    @Override
    public @Nullable WorkflowsConfig getWorkflows() {
        return settings.configs().getWorkflows();
    }

    @Override
    public String getCreatedAt() {
        return require(settings.createdAt(), "Created at timestamp");
    }

    @Override
    public String getUpdatedAt() {
        return require(settings.updatedAt(), "Updated at timestamp");
    }
}
