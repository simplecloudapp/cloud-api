package app.simplecloud.api.internal.web;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The controller's rules for list filters. A null or empty filter allows everything. The controller also splits
 * texts at commas, trims them, ignores blank ones and rejects invalid IDs and limits. The network copy does not
 * repeat that, so such requests go to the controller.
 */
public final class ListFilters {

    private static final int HIGHEST_LIMIT = 500;

    private ListFilters() {
    }

    /** Returns whether the controller searches for exactly this text. */
    public static boolean isLiteralFilter(@Nullable String text) {
        if (text == null) {
            return true;
        }
        return !text.isBlank() && !text.contains(",") && text.equals(text.trim());
    }

    public static boolean areLiteralFilters(@Nullable List<String> texts) {
        return texts == null || texts.stream().allMatch(ListFilters::isLiteralFilter);
    }

    public static boolean isValidIdFilter(@Nullable String id) {
        return id == null || Identifiers.isUuid(id);
    }

    public static boolean areValidIdFilters(@Nullable List<String> ids) {
        return ids == null || ids.stream().allMatch(ListFilters::isValidIdFilter);
    }

    public static boolean isValidLimitFilter(@Nullable Integer limit) {
        return limit == null || (limit >= 1 && limit <= HIGHEST_LIMIT);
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
