package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.internal.web.ApiErrors;
import app.simplecloud.api.internal.web.HttpPersistentServerMapper;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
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

final class HttpPersistentServerReadApi implements InternalPersistentServerReadApi {
    private static final Duration TRANSIENT_MISS_RETRY_DELAY = Duration.ofMillis(200);
    private static final int TRANSIENT_MISS_MAX_RETRIES = 2;

    private final CloudApiOptions options;
    private final PersistentServersApi persistentServersApi;
    private final QueryCache cache;
    private final Executor executor;

    HttpPersistentServerReadApi(CloudApiOptions options,
                                  PersistentServersApi persistentServersApi,
                                  QueryCache cache,
                                  Executor executor) {
        this.options = options;
        this.persistentServersApi = persistentServersApi;
        this.cache = cache;
        this.executor = executor;
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerById(String id) {
        QueryKey key = QueryKey.of("persistentServer", id);

        return cache.fetchWithTransientMissRecovery(
                key,
                () -> fetchPersistentServerByIdFromController(id),
                Objects::isNull,
                TRANSIENT_MISS_RETRY_DELAY,
                TRANSIENT_MISS_MAX_RETRIES
        ).thenApply(Optional::ofNullable);
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerByName(String name) {
        QueryKey key = QueryKey.of("persistentServer", "name", name);

        return cache.fetchWithTransientMissRecovery(
                key,
                () -> fetchPersistentServerByNameFromController(name),
                Objects::isNull,
                TRANSIENT_MISS_RETRY_DELAY,
                TRANSIENT_MISS_MAX_RETRIES
        ).thenApply(Optional::ofNullable);
    }

    @Override
    public CompletableFuture<List<PersistentServer>> getAllPersistentServers(@Nullable PersistentServerQuery submittedQuery) {
        // The caller may reuse its builder, so queued requests and refreshes read this copy.
        PersistentServerFilters query = submittedQuery == null ? null : PersistentServerFilters.copyOf(submittedQuery);
        QueryKey key = buildQueryKey(query);

        return cache.fetch(key, () -> fetchPersistentServersFromController(query));
    }

    private CompletableFuture<List<PersistentServer>> fetchPersistentServersFromController(@Nullable PersistentServerFilters query) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                List<ModelsPersistentServerSummary> servers = listPersistentServersOverHttp(query, null, null);
                return servers.stream().map(HttpPersistentServerMapper::fromSummary).toList();
            } catch (ApiException e) {
                throw ApiErrors.from(e);
            }
        }, executor);
    }

    private CompletableFuture<PersistentServer> fetchPersistentServerByNameFromController(String name) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                List<ModelsPersistentServerSummary> matches = fetchPersistentServerSummariesByName(name);
                return matches.isEmpty() ? null : HttpPersistentServerMapper.fromSummary(matches.getFirst());
            } catch (ApiException e) {
                throw ApiErrors.from(e);
            }
        }, executor);
    }

    private CompletableFuture<PersistentServer> fetchPersistentServerByIdFromController(String id) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                List<ModelsPersistentServerSummary> matches = fetchPersistentServerSummariesById(id);
                return matches.isEmpty() ? null : HttpPersistentServerMapper.fromSummary(matches.getFirst());
            } catch (ApiException e) {
                throw ApiErrors.from(e);
            }
        }, executor);
    }

    List<ModelsPersistentServerSummary> fetchPersistentServerSummariesByName(String name) throws ApiException {
        List<ModelsPersistentServerSummary> servers = listPersistentServersOverHttp(null, null, name);
        return servers.stream().filter(summary -> name.equals(summary.getName())).toList();
    }

    List<ModelsPersistentServerSummary> fetchPersistentServerSummariesById(String id) throws ApiException {
        List<ModelsPersistentServerSummary> servers = listPersistentServersOverHttp(null, id, null);
        return servers.stream().filter(summary -> id.equals(summary.getPersistentServerId())).toList();
    }

    private List<ModelsPersistentServerSummary> listPersistentServersOverHttp(
            @Nullable PersistentServerFilters query,
            @Nullable String persistentServerId,
            @Nullable String name
    ) throws ApiException {
        String tags = query == null || query.tags() == null || query.tags().isEmpty()
                ? null
                : String.join(",", query.tags());
        ModelsListPersistentServersResponse response = persistentServersApi.listPersistentServers(
                options.getNetworkId(),
                persistentServerId,
                name,
                null,
                tags,
                query != null ? query.active() : null,
                null,
                null,
                query != null ? query.serverhostId() : null,
                query != null ? query.limit() : null,
                null
        );
        List<ModelsPersistentServerSummary> servers = response.getPersistentServers();
        return servers == null ? List.of() : servers;
    }

    private QueryKey buildQueryKey(@Nullable PersistentServerFilters query) {
        if (query == null) {
            return QueryKey.of("persistentServers");
        }
        return QueryKey.of("persistentServers", "query",
                query.active(),
                query.serverhostId(),
                query.tags(),
                query.limit()
        );
    }

    private record PersistentServerFilters(
            @Nullable Boolean active,
            @Nullable String serverhostId,
            @Nullable List<String> tags,
            @Nullable Integer limit
    ) {

        static PersistentServerFilters copyOf(PersistentServerQuery query) {
            List<String> tags = query.getTags() == null ? null : List.copyOf(query.getTags());
            return new PersistentServerFilters(query.getActive(), query.getServerhostId(), tags, query.getLimit());
        }
    }
}
