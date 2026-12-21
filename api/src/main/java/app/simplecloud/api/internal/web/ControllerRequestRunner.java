package app.simplecloud.api.internal.web;

import app.simplecloud.api.web.ApiException;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Runs blocking controller requests on an executor. An {@link ApiException} fails the returned future with
 * the {@link app.simplecloud.api.CloudApiException} from {@link ApiErrors}; any other exception fails it
 * unchanged.
 */
public final class ControllerRequestRunner {

    private final Executor executor;

    public ControllerRequestRunner(Executor executor) {
        this.executor = executor;
    }

    public <T> CompletableFuture<T> call(ControllerCall<T> call) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return call.execute();
            } catch (ApiException e) {
                throw ApiErrors.from(e);
            }
        }, executor);
    }

    /** Like {@link #call}, for requests without a result. */
    public CompletableFuture<Void> run(ControllerAction action) {
        return CompletableFuture.runAsync(() -> {
            try {
                action.execute();
            } catch (ApiException e) {
                throw ApiErrors.from(e);
            }
        }, executor);
    }

    /**
     * Like {@link #call}, but answers an empty Optional when the controller answers 404 or the call returns
     * null.
     */
    public <T> CompletableFuture<Optional<T>> callOrEmptyIfNotFound(ControllerCall<@Nullable T> call) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return Optional.ofNullable(call.execute());
            } catch (ApiException e) {
                if (e.getCode() == 404) {
                    return Optional.empty();
                }
                throw ApiErrors.from(e);
            }
        }, executor);
    }

    @FunctionalInterface
    public interface ControllerCall<T> {
        T execute() throws ApiException;
    }

    @FunctionalInterface
    public interface ControllerAction {
        void execute() throws ApiException;
    }
}
