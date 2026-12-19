package app.simplecloud.api.internal.server;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.internal.web.ApiErrors;
import app.simplecloud.api.server.Server;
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

/**
 * Reads servers over HTTP, through the plugin's query cache. Lookups of one server retry a miss twice, because a
 * server that just started can be missing from the first answer.
 */
final class HttpServerReadApi implements InternalServerReadApi {

    private static final Logger LOGGER = Logger.getLogger(HttpServerReadApi.class.getName());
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
        return cache.fetchWithTransientMissRecovery(
                QueryKey.of("server", id),
                () -> fetchServerById(id),
                Objects::isNull,
                TRANSIENT_MISS_RETRY_DELAY,
                TRANSIENT_MISS_MAX_RETRIES
        ).thenApply(Optional::ofNullable);
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerByNumericalId(String groupName, int numericalId) {
        return cache.fetchWithTransientMissRecovery(
                QueryKey.of("server", "numerical", groupName, numericalId),
                () -> fetchServerByNumericalId(groupName, numericalId),
                Objects::isNull,
                TRANSIENT_MISS_RETRY_DELAY,
                TRANSIENT_MISS_MAX_RETRIES
        ).thenApply(Optional::ofNullable);
    }

    @Override
    public CompletableFuture<List<Server>> findServersByGroupName(String groupName) {
        return cache.fetch(
                QueryKey.of("servers", "group", groupName),
                () -> fetchServers(ServerFilter.ofGroupName(groupName))
        );
    }

    @Override
    public CompletableFuture<List<Server>> findServers(ServerFilter filter) {
        QueryKey key = QueryKey.of("servers", "query", filter);
        CompletableFuture<List<Server>> servers;
        if (isExactServerLookup(filter)) {
            servers = cache.fetchWithTransientMissRecovery(
                    key,
                    () -> fetchServers(filter),
                    List::isEmpty,
                    TRANSIENT_MISS_RETRY_DELAY,
                    TRANSIENT_MISS_MAX_RETRIES
            );
        } else {
            servers = cache.fetch(key, () -> fetchServers(filter));
        }
        return servers.thenApply(found -> {
            if (found.isEmpty() && isDebugEnabled()) {
                logEmptyResult(filter, key);
            }
            return found;
        });
    }

    private CompletableFuture<Server> fetchServerById(String id) {
        return CompletableFuture.supplyAsync(() -> {
            List<ModelsServerSummary> summaries = listServers(id, ServerFilter.NO_FILTER);
            return summaries.stream()
                    .filter(summary -> id.equals(summary.getServerId()))
                    .findFirst()
                    .<Server>map(ServerImpl::new)
                    .orElse(null);
        }, executor);
    }

    private CompletableFuture<Server> fetchServerByNumericalId(String groupName, int numericalId) {
        return fetchServers(ServerFilter.ofGroupNameAndNumericalId(groupName, numericalId))
                .thenApply(servers -> servers.stream()
                        .filter(server -> server.getNumericalId() == numericalId)
                        .findFirst()
                        .orElse(null));
    }

    private CompletableFuture<List<Server>> fetchServers(ServerFilter filter) {
        return CompletableFuture.supplyAsync(() -> listServers(null, filter).stream()
                .<Server>map(ServerImpl::new)
                .toList(), executor);
    }

    private List<ModelsServerSummary> listServers(@Nullable String serverId, ServerFilter filter) {
        ModelsListServersResponse response;
        try {
            response = serversApi.listServers(
                    options.getNetworkId(),
                    serverId,
                    joinOrNull(filter.serverGroupIds()),
                    joinOrNull(filter.states()),
                    filter.serverhostId(),
                    filter.persistentServerId(),
                    joinOrNull(filter.types()),
                    joinOrNull(filter.names()),
                    joinOrNull(filter.tags()),
                    joinOrNull(filter.numericalIds()),
                    filter.sortBy(),
                    filter.sortOrder(),
                    null,
                    null
            );
        } catch (ApiException e) {
            throw ApiErrors.from(e);
        }
        return response.getServers() == null ? List.of() : response.getServers();
    }

    private static boolean isExactServerLookup(ServerFilter filter) {
        return filter.names().size() == 1
                && filter.numericalIds().size() == 1
                && filter.serverGroupIds().isEmpty()
                && filter.states().isEmpty()
                && filter.serverhostId() == null
                && filter.persistentServerId() == null
                && filter.types().isEmpty()
                && filter.tags().isEmpty()
                && filter.sortBy() == null
                && filter.sortOrder() == null;
    }

    private void logEmptyResult(ServerFilter filter, QueryKey key) {
        LOGGER.warning(() -> "getAllServers returned an empty result"
                + " [runtimeServer=" + runtimeServerName()
                + ", uniqueId=" + envValue("SIMPLECLOUD_UNIQUE_ID")
                + ", group=" + envValue("SIMPLECLOUD_GROUP")
                + ", numericalId=" + envValue("SIMPLECLOUD_NUMERICAL_ID")
                + ", component=" + (options.getComponent() == null ? "" : options.getComponent())
                + ", controllerUrl=" + options.getControllerUrl()
                + ", cacheKey=" + key
                + ", query=" + filter
                + "]");
    }

    private static boolean isDebugEnabled() {
        return switch (envValue("SIMPLECLOUD_CLOUD_API_DEBUG").toLowerCase(Locale.ROOT)) {
            case "true", "1", "yes", "on" -> true;
            default -> false;
        };
    }

    private static String runtimeServerName() {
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

    private static String envValue(String key) {
        String value = System.getenv(key);
        return value == null ? "" : value.trim();
    }

    /**
     * Joins a filter list into a comma-separated query parameter, or returns null for no filter.
     */
    private static @Nullable String joinOrNull(List<?> values) {
        if (values.isEmpty()) {
            return null;
        }
        return values.stream().map(String::valueOf).collect(Collectors.joining(","));
    }
}
