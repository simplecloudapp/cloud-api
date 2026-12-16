package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.internal.networkcopy.NetworkCopyReader;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

final class NetworkCopyPersistentServerReadApi implements InternalPersistentServerReadApi {
    private final NetworkCopyReader copyReader;

    NetworkCopyPersistentServerReadApi(NetworkCopyReader copyReader) {
        this.copyReader = copyReader;
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerById(String id) {
        return copyReader.getReadableContents()
                .thenApply(contents -> Optional.ofNullable(contents.findPersistentServerById(id)));
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerByName(String name) {
        return copyReader.getReadableContents()
                .thenApply(contents -> Optional.ofNullable(contents.findPersistentServerByName(name)));
    }

    @Override
    public CompletableFuture<List<PersistentServer>> getAllPersistentServers(@Nullable PersistentServerQuery query) {
        return copyReader.getReadableContents()
                .thenApply(contents -> contents.listPersistentServers(query));
    }
}
