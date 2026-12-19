package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.CloudApiException;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * A synchronizer for a network whose Controller keeps no network copies, so every read goes over HTTP and nothing
 * waits.
 */
public final class CopiesOffSynchronizer implements NetworkCopySynchronizer {

    @Override
    public CompletableFuture<Void> awaitStartup() {
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public boolean isCopyAnswering() {
        return false;
    }

    @Override
    public CompletableFuture<NetworkCopy> getAnsweringCopy() {
        return CompletableFuture.failedFuture(
                new CloudApiException(CloudApiException.Reason.UNAVAILABLE, "network copies are off"));
    }

    @Override
    public void awaitWrite(@Nullable StateRevision writeRevision) {
    }

    @Override
    public void awaitEvent(@Nullable StateRevision eventRevision) {
    }
}
