package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.internal.web.ApiErrors;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.apis.PersistentServersApi;
import app.simplecloud.api.web.models.ModelsListPersistentServersResponse;
import app.simplecloud.api.web.models.ModelsPersistentServerSummary;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Predicate;

/**
 * Reads persistent servers over HTTP, through the plugin's query cache. Lookups of one persistent server retry a miss
 * twice, because a persistent server that was just created can be missing from the first answer.
 */
final class HttpPersistentServerReadApi implements InternalPersistentServerReadApi {

    private static final Duration TRANSIENT_MISS_RETRY_DELAY = Duration.ofMillis(200);
    private static final int TRANSIENT_MISS_MAX_RETRIES = 2;

    private final CloudApiOptions options;
    private final PersistentServersApi persistentServersApi;
    private final QueryCache cache;
    private final Executor executor;

    HttpPersistentServerReadApi(
            CloudApiOptions options,
            PersistentServersApi persistentServersApi,
            QueryCache cache,
            Executor executor
    ) {
        this.options = options;
        this.persistentServersApi = persistentServersApi;
        this.cache = cache;
        this.executor = executor;
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerById(String id) {
        return cache.fetchWithTransientMissRecovery(
                QueryKey.of("persistentServer", id),
                () -> fetchFirstPersistentServer(id, null, summary -> id.equals(summary.getPersistentServerId())),
                Objects::isNull,
                TRANSIENT_MISS_RETRY_DELAY,
                TRANSIENT_MISS_MAX_RETRIES
        ).thenApply(Optional::ofNullable);
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerByName(String name) {
        return cache.fetchWithTransientMissRecovery(
                QueryKey.of("persistentServer", "name", name),
                () -> fetchFirstPersistentServer(null, name, summary -> name.equals(summary.getName())),
                Objects::isNull,
                TRANSIENT_MISS_RETRY_DELAY,
                TRANSIENT_MISS_MAX_RETRIES
        ).thenApply(Optional::ofNullable);
    }

    @Override
    public CompletableFuture<List<PersistentServer>> findPersistentServers(PersistentServerFilter filter) {
        QueryKey key = QueryKey.of("persistentServers", "query",
                filter.active(), filter.serverhostId(), filter.tags(), filter.limit());
        return cache.fetch(key, () -> CompletableFuture.supplyAsync(
                () -> listPersistentServers(null, null, filter).stream()
                        .<PersistentServer>map(PersistentServerImpl::new)
                        .toList(),
                executor
        ));
    }

    private CompletableFuture<PersistentServer> fetchFirstPersistentServer(
            @Nullable String id,
            @Nullable String name,
            Predicate<ModelsPersistentServerSummary> exactMatch
    ) {
        return CompletableFuture.supplyAsync(() -> listPersistentServers(id, name, PersistentServerFilter.NO_FILTER)
                .stream()
                .filter(exactMatch)
                .findFirst()
                .<PersistentServer>map(PersistentServerImpl::new)
                .orElse(null), executor);
    }

    private List<ModelsPersistentServerSummary> listPersistentServers(
            @Nullable String id,
            @Nullable String name,
            PersistentServerFilter filter
    ) {
        ModelsListPersistentServersResponse response;
        try {
            response = persistentServersApi.listPersistentServers(
                    options.getNetworkId(),
                    id,
                    name,
                    null,
                    filter.tags().isEmpty() ? null : String.join(",", filter.tags()),
                    filter.active(),
                    null,
                    null,
                    filter.serverhostId(),
                    filter.limit(),
                    null
            );
        } catch (ApiException e) {
            throw ApiErrors.from(e);
        }
        return response.getPersistentServers() == null ? List.of() : response.getPersistentServers();
    }
}
