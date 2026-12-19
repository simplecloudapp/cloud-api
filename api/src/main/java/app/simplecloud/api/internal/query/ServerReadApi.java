package app.simplecloud.api.internal.query;

import app.simplecloud.api.server.Server;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

public interface ServerReadApi {
    CompletableFuture<Optional<Server>> findServerById(String id);

    CompletableFuture<Optional<Server>> findServerByNumericalId(String groupName, int numericalId);

    CompletableFuture<List<Server>> listServersByGroup(String groupName);

    CompletableFuture<List<Server>> listServers(@Nullable ServerFilters filters);
}
