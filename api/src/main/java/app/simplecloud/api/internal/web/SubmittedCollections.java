package app.simplecloud.api.internal.web;

import app.simplecloud.api.internal.ValueOrFailure;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Copies a caller's map or list when the caller submits a request, so that changes made while the
 * request waits for its executor are not sent. Only the collection is copied, not the values in it.
 *
 * <p>Copying can fail, for example while another thread changes the map. The request then fails when
 * it reads the copy, so the caller gets the error from the returned future like any other error.
 */
public final class SubmittedCollections {

    private SubmittedCollections() {
    }

    // Not Map.copyOf() or List.copyOf(): they reject nulls, and Map.copyOf() loses the order.
    public static <K, V> ValueOrFailure<Map<K, V>> copyMap(@Nullable Map<K, V> map) {
        return ValueOrFailure.of(() -> map != null ? new LinkedHashMap<>(map) : null);
    }

    public static <E> ValueOrFailure<List<E>> copyList(@Nullable List<E> list) {
        return ValueOrFailure.of(() -> list != null ? new ArrayList<>(list) : null);
    }
}
