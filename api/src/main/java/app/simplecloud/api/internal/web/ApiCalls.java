package app.simplecloud.api.internal.web;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.web.ApiException;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Runs generated client calls and converts their {@link ApiException}s with {@link ApiExceptions#from(ApiException)}
 * and invalid arguments to {@link CloudApiException.Reason#INVALID_REQUEST}.
 */
public final class ApiCalls {

    private ApiCalls() {}

    public static <T> CompletableFuture<T> supplyAsync(Call<T> call, Executor executor) {
        return CompletableFuture.supplyAsync(() -> call(call), executor);
    }

    public static CompletableFuture<Void> runAsync(Action action, Executor executor) {
        return CompletableFuture.runAsync(() -> run(action), executor);
    }

    public static <T> @Nullable T call(Call<T> call) {
        try {
            return call.call();
        } catch (ApiException e) {
            throw ApiExceptions.from(e);
        } catch (IllegalArgumentException e) {
            throw invalidRequest(e);
        }
    }

    public static void run(Action action) {
        try {
            action.run();
        } catch (ApiException e) {
            throw ApiExceptions.from(e);
        } catch (IllegalArgumentException e) {
            throw invalidRequest(e);
        }
    }

    private static CloudApiException invalidRequest(IllegalArgumentException exception) {
        return new CloudApiException(CloudApiException.Reason.INVALID_REQUEST, 0, exception.getMessage(), exception);
    }

    @FunctionalInterface
    public interface Call<T> {
        @Nullable T call() throws ApiException;
    }

    @FunctionalInterface
    public interface Action {
        void run() throws ApiException;
    }
}
