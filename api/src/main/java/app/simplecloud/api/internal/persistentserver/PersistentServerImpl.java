package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.WorkflowsConfig;
import app.simplecloud.api.internal.ServerConfigs;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.web.models.ModelsPersistentServerInfo;
import app.simplecloud.api.web.models.ModelsPersistentServerSummary;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

public class PersistentServerImpl implements PersistentServer {
    private final boolean shared;
    private final int playerCount;
    private final ModelsPersistentServerSummary summaryDelegate;
    private final ModelsPersistentServerInfo infoDelegate;
    private SourceConfig source;
    private WorkflowsConfig workflows;

    public PersistentServerImpl(ModelsPersistentServerSummary delegate) {
        this.shared = false;
        this.playerCount = delegate.getPlayerCount() == null ? 0 : Math.max(delegate.getPlayerCount(), 0);
        this.summaryDelegate = delegate;
        this.infoDelegate = null;
    }

    public static PersistentServer fromNetworkCopy(ModelsPersistentServerSummary summary, int playerCount) {
        return new PersistentServerImpl(summary, playerCount);
    }

    private PersistentServerImpl(ModelsPersistentServerSummary delegate, int playerCount) {
        this.shared = true;
        this.playerCount = Math.max(playerCount, 0);
        this.summaryDelegate = delegate;
        this.infoDelegate = null;
    }

    public PersistentServerImpl(ModelsPersistentServerInfo delegate) {
        this.shared = false;
        this.playerCount = 0;
        this.summaryDelegate = null;
        this.infoDelegate = delegate;
    }

    @Override
    public String getPersistentServerId() {
        if (summaryDelegate != null) {
            String id = summaryDelegate.getPersistentServerId();
            if (id == null) {
                throw new IllegalStateException("Persistent server ID is null");
            }
            return id;
        }
        if (infoDelegate != null) {
            String id = infoDelegate.getId();
            if (id == null) {
                throw new IllegalStateException("Persistent server ID is null");
            }
            return id;
        }
        throw new IllegalStateException("No delegate available");
    }

    @Override
    @Nullable
    public Boolean isActive() {
        if (summaryDelegate != null) {
            return summaryDelegate.getActive();
        }
        return infoDelegate != null ? infoDelegate.getActive() : null;
    }

    @Override
    @Nullable
    public Integer getPriority() {
        if (summaryDelegate != null) {
            return summaryDelegate.getPriority();
        }
        return null;
    }

    @Override
    public int getPlayerCount() {
        return playerCount;
    }

    @Override
    @Nullable
    public String getServerhostId() {
        if (summaryDelegate != null) {
            return summaryDelegate.getServerhostId();
        }
        return infoDelegate != null ? infoDelegate.getServerhostId() : null;
    }

    @Override
    public String getName() {
        String name = null;
        if (summaryDelegate != null) {
            name = summaryDelegate.getName();
        } else if (infoDelegate != null) {
            name = infoDelegate.getName();
        }
        if (name == null) {
            throw new IllegalStateException("Persistent server name is null");
        }
        return name;
    }

    @Override
    @Nullable
    public Integer getMinMemory() {
        if (summaryDelegate != null) {
            return summaryDelegate.getMinMemory();
        }
        return infoDelegate != null ? infoDelegate.getMinMemory() : null;
    }

    @Override
    @Nullable
    public Integer getMaxMemory() {
        if (summaryDelegate != null) {
            return summaryDelegate.getMaxMemory();
        }
        return infoDelegate != null ? infoDelegate.getMaxMemory() : null;
    }

    @Override
    @Nullable
    public Integer getMaxPlayers() {
        if (summaryDelegate != null) {
            return summaryDelegate.getMaxPlayers();
        }
        return infoDelegate != null ? infoDelegate.getMaxPlayers() : null;
    }

    @Override
    @Nullable
    public SourceConfig getSource() {
        if (source != null) {
            return source;
        }
        var config = summaryDelegate != null ? summaryDelegate.getSource() : infoDelegate.getSource();
        if (config == null) {
            return null;
        }
        SourceConfig result = ServerConfigs.toSource(config);
        if (!shared) {
            source = result;
        }
        return result;
    }

    @Override
    @Nullable
    public WorkflowsConfig getWorkflows() {
        if (workflows != null) {
            return workflows;
        }
        var config = summaryDelegate != null ? summaryDelegate.getWorkflows() : infoDelegate.getWorkflows();
        if (config == null) {
            return null;
        }
        WorkflowsConfig result = ServerConfigs.toWorkflows(config);
        if (!shared) {
            workflows = result;
        }
        return result;
    }

    @Override
    @Nullable
    public Map<String, Object> getProperties() {
        if (summaryDelegate != null) {
            return summaryDelegate.getProperties();
        }
        return infoDelegate != null ? infoDelegate.getProperties() : null;
    }

    @Override
    @Nullable
    public List<String> getTags() {
        if (summaryDelegate != null) {
            return summaryDelegate.getTags();
        }
        return infoDelegate != null ? infoDelegate.getTags() : null;
    }

    @Override
    public GroupServerType getType() {
        String typeStr = null;
        if (summaryDelegate != null) {
            typeStr = summaryDelegate.getType();
        } else if (infoDelegate != null) {
            typeStr = infoDelegate.getType();
        }
        if (typeStr == null) {
            throw new IllegalStateException("Persistent server type is null");
        }
        try {
            return GroupServerType.valueOf(typeStr);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Invalid persistent server type: " + typeStr, e);
        }
    }

    @Override
    public String getCreatedAt() {
        String createdAt = null;
        if (summaryDelegate != null) {
            createdAt = summaryDelegate.getCreatedAt();
        } else if (infoDelegate != null) {
            createdAt = infoDelegate.getCreatedAt();
        }
        if (createdAt == null) {
            throw new IllegalStateException("Created at timestamp is null");
        }
        return createdAt;
    }

    @Override
    public String getUpdatedAt() {
        String updatedAt = null;
        if (summaryDelegate != null) {
            updatedAt = summaryDelegate.getUpdatedAt();
        } else if (infoDelegate != null) {
            updatedAt = infoDelegate.getUpdatedAt();
        }
        if (updatedAt == null) {
            throw new IllegalStateException("Updated at timestamp is null");
        }
        return updatedAt;
    }
}
