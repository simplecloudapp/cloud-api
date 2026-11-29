package app.simplecloud.api.internal.server;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.internal.networkcopy.NetworkContents;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.web.models.ModelsServerSummary;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Answers from the network copy. A lookup of a single server that the copy lacks goes to the controller, because an id,
 * or a group name and number, learned outside this client, such as from another server, can be ahead of the copy.
 */
final class NetworkCopyServerReadApi implements InternalServerReadApi {
    private final NetworkContents contents;
    private final HttpServerReadApi httpReadApi;

    NetworkCopyServerReadApi(NetworkContents contents, HttpServerReadApi httpReadApi) {
        this.contents = contents;
        this.httpReadApi = httpReadApi;
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerById(String id) {
        ModelsServerSummary summary = contents.findServerSummaryById(id);
        if (summary == null) {
            return httpReadApi.findServerById(id);
        }
        return CompletableFuture.completedFuture(Optional.of(new ServerImpl(summary)));
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerByNumericalId(String groupName, int numericalId) {
        ServerQuery query = ServerQuery.create()
                .filterByServerGroupName(groupName)
                .filterByNumericalId(numericalId);
        List<ModelsServerSummary> matching = contents.listServerSummaries(query);
        if (matching.isEmpty()) {
            return httpReadApi.findServerByNumericalId(groupName, numericalId);
        }
        return CompletableFuture.completedFuture(Optional.of(new ServerImpl(matching.getFirst())));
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
        try {
            List<ModelsServerSummary> matching = contents.listServerSummaries(query);
            return CompletableFuture.completedFuture(toServers(matching));
        } catch (CloudApiException invalidQuery) {
            return CompletableFuture.failedFuture(invalidQuery);
        }
    }

    private static List<Server> toServers(List<ModelsServerSummary> summaries) {
        List<Server> servers = new ArrayList<>(summaries.size());
        for (ModelsServerSummary summary : summaries) {
            servers.add(new ServerImpl(summary));
        }
        return Collections.unmodifiableList(servers);
    }
}
