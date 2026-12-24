package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.persistentserver.PersistentServer;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

interface PersistentServerReader {

    CompletableFuture<Optional<PersistentServer>> findPersistentServerById(String id);

    CompletableFuture<Optional<PersistentServer>> findPersistentServerByName(String name);

    CompletableFuture<List<PersistentServer>> listPersistentServers(PersistentServerListRequest request);
}
