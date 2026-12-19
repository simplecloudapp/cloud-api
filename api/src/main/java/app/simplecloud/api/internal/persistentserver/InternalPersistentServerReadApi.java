package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.persistentserver.PersistentServer;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * The persistent server reads of {@link app.simplecloud.api.persistentserver.PersistentServerApi}, answered either
 * over HTTP or from the network copy. Both answer the same way: the same matches, in the Controller's order, newest
 * first. Callers check ids, names and filters first.
 */
interface InternalPersistentServerReadApi {

    /**
     * @param id a UUID in the standard form
     */
    CompletableFuture<Optional<PersistentServer>> findPersistentServerById(String id);

    CompletableFuture<Optional<PersistentServer>> findPersistentServerByName(String name);

    CompletableFuture<List<PersistentServer>> findPersistentServers(PersistentServerFilter filter);
}
