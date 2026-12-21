package app.simplecloud.api.internal.web;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * A copy of a caller's map or list, made when the caller submits a request, so that changes made
 * while the request waits for its executor are not sent. Only the collection is copied, not the
 * values in it.
 *
 * <p>Copying can fail, for example while another thread changes the map. The failure is kept until
 * the request reads the copy, so the caller gets it from the returned future like any other error.
 */
public record SubmittedCopy<T>(@Nullable T copy, @Nullable RuntimeException failure) {

    // Not Map.copyOf() or List.copyOf(): they reject nulls, and Map.copyOf() loses the order.
    public static <K, V> SubmittedCopy<Map<K, V>> ofMap(@Nullable Map<K, V> map) {
        return of(map, LinkedHashMap::new);
    }

    public static <E> SubmittedCopy<List<E>> ofList(@Nullable List<E> list) {
        return of(list, ArrayList::new);
    }

    private static <T> SubmittedCopy<T> of(@Nullable T original, UnaryOperator<T> copier) {
        if (original == null) {
            return new SubmittedCopy<>(null, null);
        }
        try {
            return new SubmittedCopy<>(copier.apply(original), null);
        } catch (RuntimeException e) {
            return new SubmittedCopy<>(null, e);
        }
    }

    @Nullable
    public T getOrThrow() {
        if (failure != null) {
            throw failure;
        }
        return copy;
    }
}
