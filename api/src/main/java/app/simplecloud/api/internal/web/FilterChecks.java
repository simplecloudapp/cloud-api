package app.simplecloud.api.internal.web;

import app.simplecloud.api.CloudApiException;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * Rejects invalid filters with {@link CloudApiException.Reason#INVALID_REQUEST}, whoever answers the read. The
 * controller would split a text at commas, trim it and ignore a blank one, and so answer another question than the
 * caller asked. A filter that is null is not set, so it is valid.
 *
 * <p>The public methods return the rejection as a failed future.</p>
 */
public final class FilterChecks {

    private static final int HIGHEST_LIMIT = 500;

    private FilterChecks() {
    }

    public static void checkNames(String kind, @Nullable List<String> names) {
        if (names == null) {
            return;
        }
        for (String name : names) {
            checkName(kind, name);
        }
    }

    /** Unlike the filters, the name must be set. */
    public static void checkName(String kind, @Nullable String name) {
        if (name == null || name.isBlank()) {
            throw ApiErrors.createInvalidRequest(kind + " must not be blank");
        }
        if (name.contains(",")) {
            throw ApiErrors.createInvalidRequest(
                    kind + " \"" + name + "\" contains a comma; pass several values separately"
            );
        }
        if (!name.equals(name.strip())) {
            throw ApiErrors.createInvalidRequest(kind + " \"" + name + "\" has spaces around it");
        }
    }

    public static void checkIds(String kind, @Nullable List<String> ids) {
        if (ids == null) {
            return;
        }
        checkNoNulls(kind, ids);
        for (String id : ids) {
            checkId(kind, id);
        }
    }

    public static void checkId(String kind, @Nullable String id) {
        if (id != null && !Identifiers.isUuid(id)) {
            throw ApiErrors.createInvalidRequest(
                    kind + " \"" + id + "\" is not a UUID such as 123e4567-e89b-12d3-a456-426614174000"
            );
        }
    }

    /** @param placeholder stands for all values that this version does not know, so nothing has it */
    public static <T> void checkKnown(String kind, @Nullable List<T> values, T placeholder) {
        if (values == null) {
            return;
        }
        checkNoNulls(kind, values);
        for (T value : values) {
            checkKnown(kind, value, placeholder);
        }
    }

    public static <T> void checkKnown(String kind, @Nullable T value, T placeholder) {
        if (placeholder.equals(value)) {
            throw ApiErrors.createInvalidRequest(kind + " " + value + " cannot be filtered by; use a known one");
        }
    }

    public static void checkNoNulls(String kind, @Nullable List<?> values) {
        if (values != null && values.stream().anyMatch(Objects::isNull)) {
            throw ApiErrors.createInvalidRequest(kind + " must not be null");
        }
    }

    public static void checkLimit(@Nullable Integer limit) {
        if (limit != null && (limit < 1 || limit > HIGHEST_LIMIT)) {
            throw ApiErrors.createInvalidRequest("limit must be between 1 and " + HIGHEST_LIMIT + ", not " + limit);
        }
    }

    public static void checkOneOf(String kind, @Nullable String value, List<String> allowedValues) {
        if (value != null && !allowedValues.contains(value)) {
            throw ApiErrors.createInvalidRequest(
                    kind + " \"" + value + "\" is unknown; use one of " + String.join(", ", allowedValues)
            );
        }
    }
}
