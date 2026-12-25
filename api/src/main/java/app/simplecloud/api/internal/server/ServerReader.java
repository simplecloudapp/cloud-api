package app.simplecloud.api.internal.server;

import app.simplecloud.api.server.Server;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

interface ServerReader {

    CompletableFuture<Optional<Server>> findServerById(String id);

    CompletableFuture<Optional<Server>> findServerByNumericalId(String groupName, int numericalId);

    CompletableFuture<List<Server>> listServers(ServerListRequest request);
}
