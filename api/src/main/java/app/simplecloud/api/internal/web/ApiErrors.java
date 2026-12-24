package app.simplecloud.api.internal.web;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.web.ApiException;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Converts generated client failures into {@link CloudApiException}s.
 */
public final class ApiErrors {

    private ApiErrors() {
    }

    public static CloudApiException from(ApiException exception) {
        return from(describeFailure(exception), exception);
    }

    public static CloudApiException from(String message, ApiException exception) {
        return new CloudApiException(selectReason(exception), exception.getCode(), message, exception);
    }

    public static CloudApiException createNotFound(String message) {
        return new CloudApiException(CloudApiException.Reason.NOT_FOUND, 404, message, null);
    }

    /** With the status that the controller would answer. */
    public static CloudApiException createInvalidRequest(String message) {
        return new CloudApiException(CloudApiException.Reason.INVALID_REQUEST, 400, message, null);
    }

    private static CloudApiException.Reason selectReason(ApiException exception) {
        int statusCode = exception.getCode();
        if (statusCode <= 0) {
            return isTransportFailure(exception) ? CloudApiException.Reason.UNAVAILABLE : CloudApiException.Reason.UNKNOWN;
        }
        return switch (statusCode) {
            case 400, 422 -> CloudApiException.Reason.INVALID_REQUEST;
            case 401, 403 -> CloudApiException.Reason.UNAUTHORIZED;
            case 404 -> CloudApiException.Reason.NOT_FOUND;
            case 409 -> CloudApiException.Reason.CONFLICT;
            case 408, 429, 502, 503, 504 -> CloudApiException.Reason.UNAVAILABLE;
            default -> CloudApiException.Reason.UNKNOWN;
        };
    }

    private static boolean isTransportFailure(ApiException exception) {
        return exception.getCause() instanceof IOException;
    }

    private static String describeFailure(ApiException exception) {
        int statusCode = exception.getCode();
        if (statusCode <= 0) {
            if (isTransportFailure(exception)) {
                return "Controller unreachable: " + describeCause(exception);
            }
            return "Controller request failed: " + describeException(exception);
        }
        if (statusCode < 300) {
            return describeException(exception) + " (" + statusCode + ")";
        }
        return describeErrorResponse(exception) + " (" + statusCode + ")";
    }

    private static String describeException(ApiException exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? describeCause(exception) : message;
    }

    private static String describeErrorResponse(ApiException exception) {
        String body = exception.getResponseBody();
        if (body == null || body.isBlank()) {
            return "Controller request failed";
        }
        String reportedError = findReportedError(body);
        if (reportedError != null) {
            return reportedError;
        }
        return body.length() > 200 ? body.substring(0, 200) : body;
    }

    /** Returns null when the body is not the controller's usual {@code {"error": "..."}}. */
    private static @Nullable String findReportedError(String body) {
        try {
            JsonElement json = JsonParser.parseString(body);
            if (!json.isJsonObject()) {
                return null;
            }
            JsonElement error = json.getAsJsonObject().get("error");
            if (error == null || !error.isJsonPrimitive()) {
                return null;
            }
            String message = error.getAsString();
            return message.isBlank() ? null : message;
        } catch (RuntimeException invalidJson) {
            return null;
        }
    }

    private static String describeCause(ApiException exception) {
        Throwable cause = exception.getCause();
        if (cause == null) {
            return "no response";
        }
        String message = cause.getMessage();
        return message == null || message.isBlank() ? cause.getClass().getSimpleName() : message;
    }
}
