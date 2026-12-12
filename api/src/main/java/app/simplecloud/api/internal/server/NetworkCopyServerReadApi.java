package app.simplecloud.api.internal.server;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.internal.group.GroupImpl;
import app.simplecloud.api.internal.networkcopy.ModelCopies;
import app.simplecloud.api.internal.networkcopy.NetworkContents;
import app.simplecloud.api.internal.persistentserver.PersistentServerImpl;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.web.models.ModelsPersistentServerSummary;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import app.simplecloud.api.web.models.ModelsServerSummary;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * A lookup that finds nothing in the copy ends there, even if the caller learned the ID from another server.
 */
final class NetworkCopyServerReadApi implements InternalServerReadApi {
    private final NetworkContents contents;

    NetworkCopyServerReadApi(NetworkContents contents) {
        this.contents = contents;
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerById(String id) {
        ModelsServerSummary summary = contents.findServerSummaryById(id);
        if (summary == null) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return CompletableFuture.completedFuture(Optional.of(toServer(summary)));
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerByNumericalId(String groupName, int numericalId) {
        ServerQuery query = ServerQuery.create()
                .filterByServerGroupName(groupName)
                .filterByNumericalId(numericalId);
        List<ModelsServerSummary> matching = contents.listServerSummaries(query);
        if (matching.isEmpty()) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return CompletableFuture.completedFuture(Optional.of(toServer(matching.getFirst())));
    }

    @Override
    public CompletableFuture<List<Server>> getServersByGroup(String groupName) {
        ServerQuery query = ServerQuery.create()
                .filterByServerGroupName(groupName);
        List<ModelsServerSummary> matching = contents.listServerSummaries(query);
        return CompletableFuture.completedFuture(toServers(matching));
    }

    @Override
    public CompletableFuture<List<Server>> getAllServers(@Nullable ServerQuery query) {
        List<ModelsServerSummary> matching = contents.listServerSummaries(query);
        return CompletableFuture.completedFuture(toServers(matching));
    }

    private List<Server> toServers(List<ModelsServerSummary> summaries) {
        List<Server> servers = new ArrayList<>(summaries.size());
        for (ModelsServerSummary summary : summaries) {
            servers.add(toServer(summary));
        }
        return Collections.unmodifiableList(servers);
    }

    // The copy's summaries are shared with every read, so each caller gets its own, which it may change.
    private Server toServer(ModelsServerSummary summary) {
        ModelsServerGroupSummary groupSummary = contents.findGroupSummaryOfServer(summary);
        ModelsPersistentServerSummary persistentServerSummary = contents.findPersistentServerSummaryOfServer(summary);
        Group group = groupSummary == null ? null : new GroupImpl(ModelCopies.copyDeeply(groupSummary));
        PersistentServer persistentServer = persistentServerSummary == null
                ? null
                : new PersistentServerImpl(ModelCopies.copyDeeply(persistentServerSummary));
        return new ServerImpl(ModelCopies.copyDeeply(summary), group, persistentServer);
    }
}
