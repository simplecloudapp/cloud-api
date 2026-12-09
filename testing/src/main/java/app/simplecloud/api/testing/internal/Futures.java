package app.simplecloud.api.testing.internal;

import app.simplecloud.api.CloudApiException;

import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

public final class Futures {

    private Futures() {}

    public static <T> CompletableFuture<T> call(Supplier<T> supplier) {
        try {
            return CompletableFuture.completedFuture(supplier.get());
        } catch (RuntimeException exception) {
            return CompletableFuture.failedFuture(failure(exception));
        }
    }

    public static CompletableFuture<Void> run(Runnable runnable) {
        try {
            runnable.run();
            return CompletableFuture.completedFuture(null);
        } catch (RuntimeException exception) {
            return CompletableFuture.failedFuture(failure(exception));
        }
    }

    private static RuntimeException failure(RuntimeException exception) {
        if (exception instanceof IllegalArgumentException) {
            return new CloudApiException(
                    CloudApiException.Reason.INVALID_REQUEST, 0, exception.getMessage(), exception);
        }
        return exception;
    }
}
