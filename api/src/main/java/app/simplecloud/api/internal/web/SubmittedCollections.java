package app.simplecloud.api.internal.web;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Copies a caller's map or list when the caller submits a request, so that changes made while the
 * request waits for its executor are not sent. Only the collection is copied, not the values in it.
 */
public final class SubmittedCollections {

    private SubmittedCollections() {
    }

    // Not Map.copyOf(): it rejects nulls and loses the order.
    public static <K, V> @Nullable Map<K, V> copyMap(@Nullable Map<K, V> map) {
        return map != null ? new LinkedHashMap<>(map) : null;
    }

    // Not List.copyOf(): it rejects nulls.
    public static <E> @Nullable List<E> copyList(@Nullable List<E> list) {
        return list != null ? new ArrayList<>(list) : null;
    }

    /** The copy is immutable, so it can be part of a cache key. Rejects null values. */
    public static <E> @Nullable List<E> copyFilter(@Nullable List<E> filter) {
        return filter != null ? List.copyOf(filter) : null;
    }
}
