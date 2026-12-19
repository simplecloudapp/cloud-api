package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.WorkflowsConfig;
import app.simplecloud.api.internal.ConfigCopies;
import app.simplecloud.api.persistentserver.PersistentServer;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * A persistent server of the network copy. It answers like a persistent server read over HTTP. Each configuration
 * getter returns a new copy, which the caller may change.
 */
public final class CopiedPersistentServer implements PersistentServer {

    private final PersistentServerItem item;
    private final int playerCount;

    CopiedPersistentServer(PersistentServerItem item, int playerCount) {
        this.item = item;
        this.playerCount = playerCount;
    }

    @Override
    public String getPersistentServerId() {
        return item.id();
    }

    @Override
    public String getName() {
        return item.name();
    }

    @Override
    public Integer getMinMemory() {
        return item.minMemory();
    }

    @Override
    public Integer getMaxMemory() {
        return item.maxMemory();
    }

    @Override
    public Integer getMaxPlayers() {
        return item.maxPlayers();
    }

    @Override
    public Boolean isActive() {
        return item.active();
    }

    @Override
    public Integer getPriority() {
        return item.priority();
    }

    @Override
    public int getPlayerCount() {
        return playerCount;
    }

    @Override
    public @Nullable String getServerhostId() {
        return item.serverhostId();
    }

    @Override
    public SourceConfig getSource() {
        return ConfigCopies.copyOf(item.source());
    }

    @Override
    public @Nullable WorkflowsConfig getWorkflows() {
        return ConfigCopies.copyOf(item.workflows());
    }

    @Override
    public @Nullable Map<String, Object> getProperties() {
        return item.properties();
    }

    @Override
    public List<String> getTags() {
        return item.tags();
    }

    @Override
    public GroupServerType getType() {
        return item.type();
    }

    @Override
    public String getCreatedAt() {
        return item.createdAt();
    }

    @Override
    public String getUpdatedAt() {
        return item.updatedAt();
    }
}
