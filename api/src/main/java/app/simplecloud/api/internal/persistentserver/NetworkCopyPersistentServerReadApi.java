package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.internal.cache.HttpReadCache;
import app.simplecloud.api.internal.networkcopy.NetworkContents;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

final class NetworkCopyPersistentServerReadApi {
    private final HttpReadCache httpCache;

    NetworkCopyPersistentServerReadApi(HttpReadCache httpCache) {
        this.httpCache = httpCache;
    }

    CompletableFuture<Optional<PersistentServer>> findPersistentServerById(NetworkContents contents, String id) {
        httpCache.markOutdated();
        return CompletableFuture.completedFuture(Optional.ofNullable(contents.findPersistentServerById(id)));
    }

    CompletableFuture<Optional<PersistentServer>> findPersistentServerByName(NetworkContents contents, String name) {
        httpCache.markOutdated();
        return CompletableFuture.completedFuture(Optional.ofNullable(contents.findPersistentServerByName(name)));
    }

    CompletableFuture<List<PersistentServer>> getAllPersistentServers(NetworkContents contents, @Nullable PersistentServerQuery query) {
        httpCache.markOutdated();
        return CompletableFuture.completedFuture(contents.listPersistentServers(query));
    }
}
