package app.simplecloud.api;

import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * Thrown when a request to the SimpleCloud controller fails.
 */
public class CloudApiException extends RuntimeException {

    /**
     * Why a request failed.
     */
    public enum Reason {
        /**
         * The requested resource does not exist.
         */
        NOT_FOUND,

        /**
         * The request conflicts with the current state, for example a name that is already taken.
         */
        CONFLICT,

        /**
         * The request is invalid. Either this API rejected it before sending it, or the controller did.
         */
        INVALID_REQUEST,

        /**
         * The network credentials are missing or not allowed to perform the request.
         */
        UNAUTHORIZED,

        /**
         * The controller could not be reached or is temporarily unavailable.
         */
        UNAVAILABLE,

        /**
         * Any other failure.
         */
        UNKNOWN
    }

    private final Reason reason;
    private final int statusCode;

    /**
     * Creates an exception without a status code.
     *
     * @param reason why the request failed
     * @param message the error message
     */
    public CloudApiException(Reason reason, String message) {
        this(reason, 0, message, null);
    }

    /**
     * Creates an exception.
     *
     * @param reason why the request failed
     * @param statusCode the HTTP status code, or {@code 0} if no response was received
     * @param message the error message
     * @param cause the cause, or null
     */
    public CloudApiException(Reason reason, int statusCode, @Nullable String message, @Nullable Throwable cause) {
        super(message, cause);
        this.reason = reason;
        this.statusCode = statusCode;
    }

    /**
     * Finds the {@code CloudApiException} in a failure, for example the {@link java.util.concurrent.CompletionException}
     * of a failed future.
     *
     * @param failure the failure, or null
     * @return the exception itself or its nearest cause that is a {@code CloudApiException}, or empty if there is none
     */
    public static Optional<CloudApiException> from(@Nullable Throwable failure) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof CloudApiException exception) {
                return Optional.of(exception);
            }
            current = current.getCause();
        }
        return Optional.empty();
    }

    /**
     * Returns why the request failed.
     *
     * @return the failure reason
     */
    public Reason getReason() {
        return reason;
    }

    /**
     * Returns the HTTP status code of the controller response.
     *
     * @return the status code, or {@code 0} if no response was received
     */
    public int getStatusCode() {
        return statusCode;
    }
}
