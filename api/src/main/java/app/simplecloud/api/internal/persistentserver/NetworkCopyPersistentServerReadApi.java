package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.internal.networkcopy.NetworkContents;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.web.models.ModelsPersistentServerSummary;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Answers from the network copy. A lookup of a single persistent server that the copy lacks goes to the controller,
 * because an id or a name learned outside this client, such as from another server, can be ahead of the copy.
 */
final class NetworkCopyPersistentServerReadApi implements InternalPersistentServerReadApi {
    private final NetworkContents contents;
    private final HttpPersistentServerReadApi httpReadApi;

    NetworkCopyPersistentServerReadApi(NetworkContents contents, HttpPersistentServerReadApi httpReadApi) {
        this.contents = contents;
        this.httpReadApi = httpReadApi;
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerById(String id) {
        ModelsPersistentServerSummary summary = contents.findPersistentServerSummaryById(id);
        if (summary == null) {
            return httpReadApi.findPersistentServerById(id);
        }
        return CompletableFuture.completedFuture(Optional.of(new PersistentServerImpl(summary)));
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerByName(String name) {
        ModelsPersistentServerSummary summary = contents.findPersistentServerSummaryByName(name);
        if (summary == null) {
            return httpReadApi.findPersistentServerByName(name);
        }
        return CompletableFuture.completedFuture(Optional.of(new PersistentServerImpl(summary)));
    }

    @Override
    public CompletableFuture<List<PersistentServer>> getAllPersistentServers(@Nullable PersistentServerQuery query) {
        try {
            List<ModelsPersistentServerSummary> matching = contents.listPersistentServerSummaries(query);
            return CompletableFuture.completedFuture(toPersistentServers(matching));
        } catch (CloudApiException invalidQuery) {
            return CompletableFuture.failedFuture(invalidQuery);
        }
    }

    private static List<PersistentServer> toPersistentServers(List<ModelsPersistentServerSummary> summaries) {
        List<PersistentServer> persistentServers = new ArrayList<>(summaries.size());
        for (ModelsPersistentServerSummary summary : summaries) {
            persistentServers.add(new PersistentServerImpl(summary));
        }
        return Collections.unmodifiableList(persistentServers);
    }
}
