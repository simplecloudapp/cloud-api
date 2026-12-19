package app.simplecloud.api.internal.group;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.internal.web.ApiErrors;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.apis.ServerGroupsApi;
import app.simplecloud.api.web.models.ModelsListServerGroupsResponse;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Predicate;

/**
 * Reads groups over HTTP, through the plugin's query cache. Lookups of one group retry a miss twice, because a group
 * that was just created can be missing from the first answer.
 */
final class HttpGroupReadApi implements InternalGroupReadApi {

    private static final Duration TRANSIENT_MISS_RETRY_DELAY = Duration.ofMillis(200);
    private static final int TRANSIENT_MISS_MAX_RETRIES = 2;

    private final CloudApiOptions options;
    private final ServerGroupsApi serverGroupsApi;
    private final QueryCache cache;
    private final Executor executor;

    HttpGroupReadApi(CloudApiOptions options, ServerGroupsApi serverGroupsApi, QueryCache cache, Executor executor) {
        this.options = options;
        this.serverGroupsApi = serverGroupsApi;
        this.cache = cache;
        this.executor = executor;
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupById(String id) {
        return cache.fetchWithTransientMissRecovery(
                QueryKey.of("group", id),
                () -> fetchFirstGroup(id, null, summary -> id.equals(summary.getServerGroupId())),
                Objects::isNull,
                TRANSIENT_MISS_RETRY_DELAY,
                TRANSIENT_MISS_MAX_RETRIES
        ).thenApply(Optional::ofNullable);
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupByName(String name) {
        return cache.fetchWithTransientMissRecovery(
                QueryKey.of("group", "name", name),
                () -> fetchFirstGroup(null, name, summary -> name.equals(summary.getName())),
                Objects::isNull,
                TRANSIENT_MISS_RETRY_DELAY,
                TRANSIENT_MISS_MAX_RETRIES
        ).thenApply(Optional::ofNullable);
    }

    @Override
    public CompletableFuture<List<Group>> findGroups(GroupFilter filter) {
        QueryKey key = QueryKey.of("groups", "query", filter.type(), filter.tag(), filter.limit());
        return cache.fetch(key, () -> CompletableFuture.supplyAsync(
                () -> listGroups(null, null, filter).stream()
                        .<Group>map(GroupImpl::new)
                        .toList(),
                executor
        ));
    }

    private CompletableFuture<Group> fetchFirstGroup(
            @Nullable String id,
            @Nullable String name,
            Predicate<ModelsServerGroupSummary> exactMatch
    ) {
        return CompletableFuture.supplyAsync(() -> listGroups(id, name, GroupFilter.NO_FILTER).stream()
                .filter(exactMatch)
                .findFirst()
                .<Group>map(GroupImpl::new)
                .orElse(null), executor);
    }

    private List<ModelsServerGroupSummary> listGroups(@Nullable String id, @Nullable String name, GroupFilter filter) {
        ModelsListServerGroupsResponse response;
        try {
            response = serverGroupsApi.listServerGroups(
                    options.getNetworkId(),
                    id,
                    name,
                    filter.type() == null ? null : filter.type().name(),
                    filter.tag(),
                    null,
                    null,
                    null,
                    filter.limit(),
                    null
            );
        } catch (ApiException e) {
            throw ApiErrors.from(e);
        }
        return response.getServerGroups() == null ? List.of() : response.getServerGroups();
    }
}
