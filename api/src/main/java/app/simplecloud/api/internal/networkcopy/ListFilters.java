package app.simplecloud.api.internal.networkcopy;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Applies the filters of a list request like the controller. A missing or empty filter allows everything. IDs match
 * in upper and lower case.
 */
public final class ListFilters {

    private ListFilters() {
    }

    public static <T> boolean allows(@Nullable List<T> filter, T value) {
        return filter == null || filter.isEmpty() || filter.contains(value);
    }

    public static <T> boolean allowsAny(@Nullable List<T> filter, List<T> values) {
        return filter == null || filter.isEmpty() || values.stream().anyMatch(filter::contains);
    }

    public static boolean allowsId(@Nullable String filter, @Nullable String id) {
        return filter == null || filter.equalsIgnoreCase(id);
    }

    public static boolean allowsId(@Nullable List<String> filter, @Nullable String id) {
        return filter == null || filter.isEmpty() || filter.stream().anyMatch(allowed -> allowed.equalsIgnoreCase(id));
    }
}
