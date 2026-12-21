package app.simplecloud.api.internal.web;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.web.ApiException;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ControllerRequestRunnerTest {

    private final ControllerRequestRunner requestRunner = new ControllerRequestRunner(Runnable::run);

    @Test
    void call_runsOnlyOnTheGivenExecutor() {
        List<Runnable> queued = new ArrayList<>();
        ControllerRequestRunner queuedRequestRunner = new ControllerRequestRunner(queued::add);

        CompletableFuture<String> answer = queuedRequestRunner.call(() -> "answer");

        assertFalse(answer.isDone());
        queued.getFirst().run();
        assertEquals("answer", answer.join());
    }

    @Test
    void call_withControllerNotFound_failsAsNotFound() {
        CompletableFuture<String> answer = requestRunner.call(() -> {
            throw controllerError(404);
        });

        assertEquals(CloudApiException.Reason.NOT_FOUND, cloudApiFailure(answer).getReason());
    }

    @Test
    void call_withOtherException_failsWithItUnchanged() {
        IllegalArgumentException invalid = new IllegalArgumentException("limit");

        CompletableFuture<String> answer = requestRunner.call(() -> {
            throw invalid;
        });

        CompletionException error = assertThrows(CompletionException.class, answer::join);
        assertSame(invalid, error.getCause());
    }

    @Test
    void run_withControllerError_failsLikeCall() {
        CompletableFuture<Void> answer = requestRunner.run(() -> {
            throw controllerError(409);
        });

        assertEquals(CloudApiException.Reason.CONFLICT, cloudApiFailure(answer).getReason());
    }

    @Test
    void run_cancelledBeforeItStarts_doesNotExecute() {
        List<Runnable> queued = new ArrayList<>();
        List<String> executed = new ArrayList<>();
        ControllerRequestRunner queuedRequestRunner = new ControllerRequestRunner(queued::add);

        queuedRequestRunner.run(() -> executed.add("request")).cancel(false);
        queued.getFirst().run();

        assertEquals(List.of(), executed);
    }

    @Test
    void callOrEmptyIfNotFound_withControllerNotFound_answersEmpty() {
        CompletableFuture<Optional<String>> answer = requestRunner.callOrEmptyIfNotFound(() -> {
            throw controllerError(404);
        });

        assertEquals(Optional.empty(), answer.join());
    }

    @Test
    void callOrEmptyIfNotFound_withNull_answersEmpty() {
        CompletableFuture<Optional<String>> answer = requestRunner.callOrEmptyIfNotFound(() -> null);

        assertEquals(Optional.empty(), answer.join());
    }

    @Test
    void callOrEmptyIfNotFound_withOtherControllerError_fails() {
        CompletableFuture<Optional<String>> answer = requestRunner.callOrEmptyIfNotFound(() -> {
            throw controllerError(503);
        });

        assertEquals(CloudApiException.Reason.UNAVAILABLE, cloudApiFailure(answer).getReason());
    }

    private static ApiException controllerError(int statusCode) {
        return new ApiException(statusCode, "Error", null, "{\"error\":\"failed\"}");
    }

    private static CloudApiException cloudApiFailure(CompletableFuture<?> answer) {
        CompletionException error = assertThrows(CompletionException.class, answer::join);
        return assertInstanceOf(CloudApiException.class, error.getCause());
    }
}
