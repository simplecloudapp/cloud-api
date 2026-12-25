package app.simplecloud.api.internal.group;

import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.internal.cache.RetryingLookups;
import app.simplecloud.api.internal.cache.GroupCacheKeys;
import app.simplecloud.api.internal.web.ControllerRequestRunner;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/** Reads groups from the cache, and asks the controller for what the cache does not hold. */
final class CachedGroupReader implements GroupReader {

    private final QueryCache cache;
    private final HttpGroupReader httpGroupReader;
    private final ControllerRequestRunner requestRunner;

    CachedGroupReader(QueryCache cache, HttpGroupReader httpGroupReader, ControllerRequestRunner requestRunner) {
        this.cache = cache;
        this.httpGroupReader = httpGroupReader;
        this.requestRunner = requestRunner;
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupById(String id) {
        return RetryingLookups.findOne(cache, GroupCacheKeys.createIdKey(id), () -> requestGroupById(id));
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupByName(String name) {
        return RetryingLookups.findOne(cache, GroupCacheKeys.createNameKey(name), () -> requestGroupByName(name));
    }

    @Override
    public CompletableFuture<List<Group>> listGroups(GroupListRequest request) {
        // Every caller gets the cached list, so each one needs its own copy to edit.
        return cache.fetch(request.cacheKey(), () -> requestGroups(request)).thenApply(ArrayList::new);
    }

    private CompletableFuture<Group> requestGroupById(String id) {
        return requestRunner.call(() -> httpGroupReader.findGroupById(id));
    }

    private CompletableFuture<Group> requestGroupByName(String name) {
        return requestRunner.call(() -> httpGroupReader.findGroupByName(name));
    }

    private CompletableFuture<List<Group>> requestGroups(GroupListRequest request) {
        return requestRunner.call(() -> httpGroupReader.listGroups(request));
    }
}
