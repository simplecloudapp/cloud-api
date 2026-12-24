package app.simplecloud.api.internal.web;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Creates editable copies of maps and lists, including the maps and lists inside them. Plugins can get the same
 * server, group or player, so each call gets its own copy and no plugin can change another one's data. What a caller
 * passes in is copied too, so that changes made while the request waits for its executor are not sent.
 */
public final class CollectionCopies {

    private CollectionCopies() {
    }

    // Not Map.copyOf(): it rejects nulls, loses the order and is read-only.
    public static <K, V> @Nullable Map<K, V> copyMap(@Nullable Map<K, V> map) {
        if (map == null) {
            return null;
        }
        Map<K, V> copy = new LinkedHashMap<>();
        map.forEach((key, value) -> copy.put(key, copyValue(value)));
        return copy;
    }

    public static <K, V> Map<K, V> copyMapOrEmpty(@Nullable Map<K, V> map) {
        return map != null ? copyMap(map) : new LinkedHashMap<>();
    }

    // Not List.copyOf(): it rejects nulls and is read-only.
    public static <E> @Nullable List<E> copyList(@Nullable List<E> list) {
        if (list == null) {
            return null;
        }
        List<E> copy = new ArrayList<>();
        list.forEach(element -> copy.add(copyValue(element)));
        return copy;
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
