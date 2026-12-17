package app.simplecloud.api.internal.server;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.web.ApiErrors;
import app.simplecloud.api.internal.web.HttpServerMapper;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.ServerState;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.apis.ServersApi;
import app.simplecloud.api.web.models.ModelsListServersResponse;
import app.simplecloud.api.web.models.ModelsServerSummary;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.logging.Logger;
import java.util.stream.Collectors;

final class HttpServerReadApi implements InternalServerReadApi {
    private static final ServerFilters NO_FILTERS = ServerFilters.copyOf(ServerQuery.create());
    // Logs under ServerApiImpl's name, so existing log filters keep matching.
    private static final Logger LOGGER = Logger.getLogger("app.simplecloud.api.internal.server.ServerApiImpl");
    private static final Duration TRANSIENT_MISS_RETRY_DELAY = Duration.ofMillis(200);
    private static final int TRANSIENT_MISS_MAX_RETRIES = 2;

    private final CloudApiOptions options;
    private final ServersApi serversApi;
    private final QueryCache cache;
    private final Executor executor;

    HttpServerReadApi(CloudApiOptions options, ServersApi serversApi, QueryCache cache, Executor executor) {
        this.options = options;
        this.serversApi = serversApi;
        this.cache = cache;
        this.executor = executor;
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerById(String id) {
        QueryKey key = QueryKey.of("server", id);

        return cache.fetchWithTransientMissRecovery(
                key,
                () -> fetchServerByIdFromController(id),
                Objects::isNull,
                TRANSIENT_MISS_RETRY_DELAY,
                TRANSIENT_MISS_MAX_RETRIES
        ).thenApply(Optional::ofNullable);
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerByNumericalId(String groupName, int numericalId) {
        QueryKey key = QueryKey.of("server", "numerical", groupName, numericalId);

        return cache.fetchWithTransientMissRecovery(
                key,
                () -> fetchServerByNumericalIdFromController(groupName, numericalId),
                Objects::isNull,
                TRANSIENT_MISS_RETRY_DELAY,
                TRANSIENT_MISS_MAX_RETRIES
        ).thenApply(Optional::ofNullable);
    }

    @Override
    public CompletableFuture<List<Server>> getServersByGroup(String groupName) {
        QueryKey key = QueryKey.of("servers", "group", groupName);

        ServerQuery query = ServerQuery.create().filterByServerGroupName(groupName);
        ServerFilters filters = ServerFilters.copyOf(query);
        return cache.fetch(key, () -> fetchServersFromController(filters));
    }

    @Override
    public CompletableFuture<List<Server>> getAllServers(@Nullable ServerQuery submittedQuery) {
        // The caller may reuse its builder, so queued requests and refreshes read this copy.
        ServerFilters query = submittedQuery == null ? null : ServerFilters.copyOf(submittedQuery);
        QueryKey key = buildQueryKey(query);

        CompletableFuture<List<Server>> future;
        if (isExactServerLookup(query)) {
            future = cache.fetchWithTransientMissRecovery(
                    key,
                    () -> fetchServersFromController(query),
                    List::isEmpty,
                    TRANSIENT_MISS_RETRY_DELAY,
                    TRANSIENT_MISS_MAX_RETRIES
            );
        } else {
            future = cache.fetch(key, () -> fetchServersFromController(query));
        }

        return future.thenApply(servers -> {
            if (debugEmptyServerResultsEnabled() && servers.isEmpty()) {
                logEmptyServerResult(query, key);
            }
            return servers;
        });
    }

    private CompletableFuture<Server> fetchServerByIdFromController(String id) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                ModelsListServersResponse response = listServersOverHttp(null, id);
                List<ModelsServerSummary> servers = response.getServers();
                if (servers == null || servers.isEmpty()) {
                    return null;
                }
                return servers.stream()
                        .filter(summary -> id.equals(summary.getServerId()))
                        .findFirst()
                        .<Server>map(HttpServerMapper::fromSummary)
                        .orElse(null);
            } catch (ApiException e) {
                throw ApiErrors.from(e);
            }
        }, executor);
    }

    private ModelsListServersResponse listServersOverHttp(@Nullable ServerFilters query, @Nullable String serverId) throws ApiException {
        ServerFilters filters = query == null ? NO_FILTERS : query;
        return serversApi.listServers(
                options.getNetworkId(),
                serverId,
                joinValues(filters.serverGroupIds()),
                joinNames(filters.states()),
                filters.serverhostId(),
                filters.persistentServerId(),
                joinNames(filters.serverGroupTypes()),
                joinValues(filters.serverGroupNames()),
                joinValues(filters.serverGroupTags()),
                joinValues(filters.numericalIds()),
                filters.sortBy(),
                filters.sortOrder(),
                null,
                null
        );
    }

    private static @Nullable String joinNames(@Nullable List<? extends Enum<?>> values) {
        return values == null || values.isEmpty() ? null : values.stream().map(Enum::name).collect(Collectors.joining(","));
    }

    private static @Nullable String joinValues(@Nullable List<?> values) {
        return values == null || values.isEmpty() ? null : values.stream().map(Object::toString).collect(Collectors.joining(","));
    }

    private CompletableFuture<Server> fetchServerByNumericalIdFromController(String groupName, int numericalId) {
        ServerQuery query = ServerQuery.create()
                .filterByServerGroupName(groupName)
                .filterByNumericalId(numericalId);

        return fetchServersFromController(ServerFilters.copyOf(query))
                .thenApply(servers -> servers.stream()
                        .filter(server -> server.getNumericalId() == numericalId)
                        .findFirst()
                        .orElse(null));
    }

    private CompletableFuture<List<Server>> fetchServersFromController(@Nullable ServerFilters query) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                ModelsListServersResponse serversResponse = listServersOverHttp(query, null);

                List<ModelsServerSummary> servers = serversResponse.getServers();
                if (servers == null) {
                    return List.of();
                }

                return servers.stream()
                        .<Server>map(HttpServerMapper::fromSummary)
                        .toList();
            } catch (ApiException e) {
                throw ApiErrors.from(e);
            }
        }, executor);
    }

    private QueryKey buildQueryKey(@Nullable ServerFilters query) {
        if (query == null) {
            return QueryKey.of("servers");
        }
        return QueryKey.of("servers", "query",
                query.serverGroupIds(),
                query.states(),
                query.serverhostId(),
                query.persistentServerId(),
                query.serverGroupTypes(),
                query.serverGroupNames(),
                query.serverGroupTags(),
                query.numericalIds(),
                query.sortBy(),
                query.sortOrder()
        );
    }

    private boolean isExactServerLookup(@Nullable ServerFilters query) {
        return query != null
                && hasExactlyOneValue(query.serverGroupNames())
                && hasExactlyOneValue(query.numericalIds())
                && isNullOrEmpty(query.serverGroupIds())
                && isNullOrEmpty(query.states())
                && isBlank(query.serverhostId())
                && isBlank(query.persistentServerId())
                && isNullOrEmpty(query.serverGroupTypes())
                && isNullOrEmpty(query.serverGroupTags())
                && isBlank(query.sortBy())
                && isBlank(query.sortOrder());
    }

    private boolean hasExactlyOneValue(@Nullable List<?> values) {
        return values != null && values.size() == 1 && values.getFirst() != null;
    }

    private boolean isNullOrEmpty(@Nullable List<?> values) {
        return values == null || values.isEmpty();
    }

    private boolean isBlank(@Nullable String value) {
        return value == null || value.isBlank();
    }

    private boolean debugEmptyServerResultsEnabled() {
        return switch (envValue("SIMPLECLOUD_CLOUD_API_DEBUG").toLowerCase(Locale.ROOT)) {
            case "true", "1", "yes", "on" -> true;
            default -> false;
        };
    }

    private String envValue(String key) {
        String value = System.getenv(key);
        return value == null ? "" : value.trim();
    }

    private void logEmptyServerResult(@Nullable ServerFilters query, QueryKey key) {
        LOGGER.warning(() -> "getAllServers returned an empty result"
                + " [runtimeServer=" + runtimeServerName()
                + ", uniqueId=" + envValue("SIMPLECLOUD_UNIQUE_ID")
                + ", group=" + envValue("SIMPLECLOUD_GROUP")
                + ", numericalId=" + envValue("SIMPLECLOUD_NUMERICAL_ID")
                + ", component=" + (options.getComponent() == null ? "" : options.getComponent())
                + ", controllerUrl=" + options.getControllerUrl()
                + ", cacheKey=" + key
                + ", query=" + describeQuery(query)
                + "]");
    }

    private String runtimeServerName() {
        String groupName = envValue("SIMPLECLOUD_GROUP");
        String numericalId = envValue("SIMPLECLOUD_NUMERICAL_ID");
        if (!groupName.isBlank() && !numericalId.isBlank()) {
            return groupName + "-" + numericalId;
        }
        if (!groupName.isBlank()) {
            return groupName;
        }
        return envValue("SIMPLECLOUD_UNIQUE_ID");
    }

    private String describeQuery(@Nullable ServerFilters query) {
        if (query == null) {
            return "null";
        }

        return "{serverGroupIds=" + query.serverGroupIds()
                + ", states=" + query.states()
                + ", serverhostId=" + query.serverhostId()
                + ", persistentServerId=" + query.persistentServerId()
                + ", serverGroupTypes=" + query.serverGroupTypes()
                + ", serverGroupNames=" + query.serverGroupNames()
                + ", serverGroupTags=" + query.serverGroupTags()
                + ", numericalIds=" + query.numericalIds()
                + ", sortBy=" + query.sortBy()
                + ", sortOrder=" + query.sortOrder()
                + "}";
    }

    private record ServerFilters(@Nullable List<String> serverGroupIds,
                                 @Nullable List<ServerState> states,
                                 @Nullable String serverhostId,
                                 @Nullable String persistentServerId,
                                 @Nullable List<GroupServerType> serverGroupTypes,
                                 @Nullable List<String> serverGroupNames,
                                 @Nullable List<String> serverGroupTags,
                                 @Nullable List<Integer> numericalIds,
                                 @Nullable String sortBy,
                                 @Nullable String sortOrder) {

        // List.copyOf refuses null elements; callers check the query for them first.
        static ServerFilters copyOf(ServerQuery query) {
            return new ServerFilters(
                    copyList(query.getServerGroupIds()),
                    copyList(query.getStates()),
                    query.getServerhostId(),
                    query.getPersistentServerId(),
                    copyList(query.getServerGroupTypes()),
                    copyList(query.getServerGroupNames()),
                    copyList(query.getServerGroupTags()),
                    copyList(query.getNumericalIds()),
                    query.getSortBy(),
                    query.getSortOrder()
            );
        }

        @Nullable
        private static <T> List<T> copyList(@Nullable List<T> values) {
            return values == null ? null : List.copyOf(values);
        }
    }
}
