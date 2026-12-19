package app.simplecloud.api.internal.query;

import app.simplecloud.api.persistentserver.PersistentServer;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

public interface PersistentServerReadApi {
    CompletableFuture<Optional<PersistentServer>> findPersistentServerById(String id);

    CompletableFuture<Optional<PersistentServer>> findPersistentServerByName(String name);

    CompletableFuture<List<PersistentServer>> listPersistentServers(@Nullable PersistentServerFilters filters);
}
