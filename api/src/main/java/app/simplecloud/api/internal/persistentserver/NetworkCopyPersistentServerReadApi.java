package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

final class NetworkCopyPersistentServerReadApi implements InternalPersistentServerReadApi {
    private final NetworkCopy networkCopy;

    NetworkCopyPersistentServerReadApi(NetworkCopy networkCopy) {
        this.networkCopy = networkCopy;
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerById(String id) {
        return networkCopy.getReadableContents()
                .thenApply(contents -> Optional.ofNullable(contents.findPersistentServerById(id)));
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerByName(String name) {
        return networkCopy.getReadableContents()
                .thenApply(contents -> Optional.ofNullable(contents.findPersistentServerByName(name)));
    }

    @Override
    public CompletableFuture<List<PersistentServer>> getAllPersistentServers(@Nullable PersistentServerQuery query) {
        return networkCopy.getReadableContents()
                .thenApply(contents -> contents.listPersistentServers(query));
    }
}
