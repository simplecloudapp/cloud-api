package app.simplecloud.api.internal.web;

import app.simplecloud.api.CloudApiException;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Checks the values of read filters before any request, so that reads over HTTP and from the network copy reject
 * the same values with {@link CloudApiException.Reason#INVALID_REQUEST}. The Controller splits list parameters at
 * commas and trims their values, so names and tags with commas or surrounding whitespace would ask for something
 * else than the caller meant.
 */
public final class FilterValues {

    private static final int MAX_LIMIT = 500;

    private FilterValues() {
    }

    public static String requireName(@Nullable String name, String what) {
        if (name == null || name.isEmpty()) {
            throw invalid(what + " must not be empty");
        }
        if (name.indexOf(',') >= 0 || name.indexOf('\0') >= 0) {
            throw invalid(what + " must not contain commas or NUL characters: " + name);
        }
        if (isSpaceOrControl(name.codePointAt(0)) || isSpaceOrControl(name.codePointBefore(name.length()))) {
            throw invalid(what + " must not start or end with whitespace or control characters: " + name);
        }
        return name;
    }

    /**
     * @return the names, or an empty list for null
     */
    public static List<String> requireNames(@Nullable List<String> names, String what) {
        List<String> checked = new ArrayList<>();
        for (String name : requireElements(names, what)) {
            checked.add(requireName(name, what));
        }
        return List.copyOf(checked);
    }

    /**
     * @return the UUID in lower case, the form in which the Controller returns ids
     */
    public static String requireUuid(@Nullable String id, String what) {
        if (!Identifiers.isUuid(id)) {
            throw invalid(what + " must be a UUID: " + id);
        }
        return id.toLowerCase(Locale.ROOT);
    }

    /**
     * @return the UUIDs in lower case, or an empty list for null
     */
    public static List<String> requireUuids(@Nullable List<String> ids, String what) {
        List<String> checked = new ArrayList<>();
        for (String id : requireElements(ids, what)) {
            checked.add(requireUuid(id, what));
        }
        return List.copyOf(checked);
    }

    /**
     * @return a copy of the values, or an empty list for null
     */
    public static <T> List<T> requireElements(@Nullable List<T> values, String what) {
        if (values == null) {
            return List.of();
        }
        for (T value : values) {
            if (value == null) {
                throw invalid(what + " must not contain null");
            }
        }
        return List.copyOf(values);
    }

    public static @Nullable Integer requireLimit(@Nullable Integer limit) {
        if (limit == null) {
            return null;
        }
        if (limit < 1 || limit > MAX_LIMIT) {
            throw invalid("limit must be between 1 and " + MAX_LIMIT + ": " + limit);
        }
        return limit;
    }

    public static CloudApiException invalid(String message) {
        return new CloudApiException(CloudApiException.Reason.INVALID_REQUEST, message);
    }

    private static boolean isSpaceOrControl(int codePoint) {
        return Character.isWhitespace(codePoint)
                || Character.isSpaceChar(codePoint)
                || Character.isISOControl(codePoint);
    }
}
