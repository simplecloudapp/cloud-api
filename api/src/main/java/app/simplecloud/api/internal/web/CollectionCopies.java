package app.simplecloud.api.internal.web;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Creates read-only copies of maps and lists, including the maps and lists inside them. Plugins can get the same
 * object, so they must not change it for each other. What a caller passes in is copied too, so that changes made
 * while the request waits for its executor are not sent.
 */
public final class CollectionCopies {

    private CollectionCopies() {
    }

    // Not Map.copyOf(): it rejects nulls and loses the order.
    public static <K, V> @Nullable Map<K, V> copyMap(@Nullable Map<K, V> map) {
        if (map == null) {
            return null;
        }
        Map<K, V> copy = new LinkedHashMap<>();
        map.forEach((key, value) -> copy.put(key, copyValue(value)));
        return Collections.unmodifiableMap(copy);
    }

    public static <K, V> Map<K, V> copyMapOrEmpty(@Nullable Map<K, V> map) {
        return map != null ? copyMap(map) : Map.of();
    }

    // Not List.copyOf(): it rejects nulls.
    public static <E> @Nullable List<E> copyList(@Nullable List<E> list) {
        if (list == null) {
            return null;
        }
        List<E> copy = new ArrayList<>();
        list.forEach(element -> copy.add(copyValue(element)));
        return Collections.unmodifiableList(copy);
    }

    // A map is copied to a map and a list to a list, so the type stays.
    @SuppressWarnings("unchecked")
    private static <V> V copyValue(V value) {
        if (value instanceof Map<?, ?> map) {
            return (V) copyMap(map);
        }
        if (value instanceof List<?> list) {
            return (V) copyList(list);
        }
        return value;
    }
}
