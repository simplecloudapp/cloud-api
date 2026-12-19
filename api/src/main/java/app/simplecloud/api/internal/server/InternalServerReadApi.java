package app.simplecloud.api.internal.server;

import app.simplecloud.api.server.Server;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * The server reads of {@link app.simplecloud.api.server.ServerApi}, answered either over HTTP or from the network
 * copy. Both answer the same way: the same matches, in the same order. Callers check ids, names and filters first.
 */
interface InternalServerReadApi {

    /**
     * @param id a UUID in the standard form
     */
    CompletableFuture<Optional<Server>> findServerById(String id);

    /**
     * Finds the first server, in the Controller's default order, whose group or persistent server has this name and
     * that has this numerical id.
     */
    CompletableFuture<Optional<Server>> findServerByNumericalId(String groupName, int numericalId);

    /**
     * Finds the servers whose group or persistent server has this name, in the Controller's default order.
     */
    CompletableFuture<List<Server>> findServersByGroupName(String groupName);

    CompletableFuture<List<Server>> findServers(ServerFilter filter);
}
