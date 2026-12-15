package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.internal.cache.HttpReadCache;
import app.simplecloud.api.internal.networkcopy.NetworkContents;
import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

final class NetworkCopyPersistentServerReadApi implements InternalPersistentServerReadApi {
    private final NetworkCopySynchronizer synchronizer;
    private final HttpReadCache httpCache;

    NetworkCopyPersistentServerReadApi(NetworkCopySynchronizer synchronizer, HttpReadCache httpCache) {
        this.synchronizer = synchronizer;
        this.httpCache = httpCache;
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerById(String id) {
        NetworkContents contents = synchronizer.takeSelectedCopy();
        httpCache.markOutdated();
        return CompletableFuture.completedFuture(Optional.ofNullable(contents.findPersistentServerById(id)));
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerByName(String name) {
        NetworkContents contents = synchronizer.takeSelectedCopy();
        httpCache.markOutdated();
        return CompletableFuture.completedFuture(Optional.ofNullable(contents.findPersistentServerByName(name)));
    }

    @Override
    public CompletableFuture<List<PersistentServer>> getAllPersistentServers(@Nullable PersistentServerQuery query) {
        NetworkContents contents = synchronizer.takeSelectedCopy();
        httpCache.markOutdated();
        return CompletableFuture.completedFuture(contents.listPersistentServers(query));
    }
}
