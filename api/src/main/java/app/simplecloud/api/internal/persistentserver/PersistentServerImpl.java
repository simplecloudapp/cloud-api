package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.SourceType;
import app.simplecloud.api.group.WorkflowWhen;
import app.simplecloud.api.group.WorkflowsConfig;
import app.simplecloud.api.internal.ReadOnlyCopies;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.web.models.ModelsPersistentServerInfo;
import app.simplecloud.api.web.models.ModelsPersistentServerSummary;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A persistent server read over HTTP or received in an event. Persistent servers are shared through the query cache,
 * so the properties and tags are read-only, and each configuration getter returns a new object the caller may change.
 */
public class PersistentServerImpl implements PersistentServer {
    private final ModelsPersistentServerSummary summaryDelegate;
    private final ModelsPersistentServerInfo infoDelegate;
    private final @Nullable Map<String, Object> properties;
    private final @Nullable List<String> tags;

    public PersistentServerImpl(ModelsPersistentServerSummary delegate) {
        this.summaryDelegate = delegate;
        this.infoDelegate = null;
        this.properties = delegate.getProperties() == null ? null : ReadOnlyCopies.ofJsonObject(delegate.getProperties());
        this.tags = delegate.getTags() == null ? null : ReadOnlyCopies.ofList(delegate.getTags());
    }

    public PersistentServerImpl(ModelsPersistentServerInfo delegate) {
        this.summaryDelegate = null;
        this.infoDelegate = delegate;
        this.properties = delegate.getProperties() == null ? null : ReadOnlyCopies.ofJsonObject(delegate.getProperties());
        this.tags = delegate.getTags() == null ? null : ReadOnlyCopies.ofList(delegate.getTags());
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
        if (summaryDelegate != null) {
            Integer count = summaryDelegate.getPlayerCount();
            return count != null ? Math.max(count, 0) : 0;
        }

        return 0;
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
        app.simplecloud.api.web.models.ModelsSourceConfig config = null;
        if (summaryDelegate != null) {
            config = summaryDelegate.getSource();
        } else if (infoDelegate != null) {
            config = infoDelegate.getSource();
        }
        return config == null ? null : convertSourceConfig(config);
    }

    @Override
    @Nullable
    public WorkflowsConfig getWorkflows() {
        app.simplecloud.api.web.models.ModelsWorkflowsConfig config = null;
        if (summaryDelegate != null) {
            config = summaryDelegate.getWorkflows();
        } else if (infoDelegate != null) {
            config = infoDelegate.getWorkflows();
        }
        return config == null ? null : convertWorkflowsConfig(config);
    }

    @Override
    @Nullable
    public Map<String, Object> getProperties() {
        return properties;
    }

    @Override
    @Nullable
    public List<String> getTags() {
        return tags;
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

    private SourceConfig convertSourceConfig(app.simplecloud.api.web.models.ModelsSourceConfig config) {
        SourceConfig result = new SourceConfig();
        String typeStr = config.getType() == null ? null : config.getType().getValue();
        if (typeStr != null) {
            try {
                result.setType(SourceType.valueOf(typeStr.toUpperCase()));
            } catch (IllegalArgumentException ignored) {
            }
        }
        result.setBlueprint(config.getBlueprint());
        result.setImage(config.getImage());
        return result;
    }

    private WorkflowsConfig convertWorkflowsConfig(app.simplecloud.api.web.models.ModelsWorkflowsConfig config) {
        WorkflowsConfig result = new WorkflowsConfig();
        result.setManual(copyOf(config.getManual()));
        if (config.getWhen() != null) {
            WorkflowWhen when = new WorkflowWhen();
            when.setStart(copyOf(config.getWhen().getStart()));
            when.setStop(copyOf(config.getWhen().getStop()));
            result.setWhen(when);
        }
        return result;
    }

    private static @Nullable List<String> copyOf(@Nullable List<String> values) {
        return values == null ? null : new ArrayList<>(values);
    }
}
