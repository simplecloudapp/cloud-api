package app.simplecloud.api.internal;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Read-only copies of the maps and lists the Cloud API returns, so that a plugin cannot change what it or another
 * plugin reads later.
 */
public final class ReadOnlyCopies {

    private ReadOnlyCopies() {
    }

    /**
     * Copies a JSON object as Gson reads it, nested objects and arrays included. Keeps the key order and null values.
     */
    public static Map<String, Object> ofJsonObject(Map<String, ?> object) {
        Map<String, Object> copy = new LinkedHashMap<>();
        object.forEach((key, value) -> copy.put(key, ofJsonValue(value)));
        return Collections.unmodifiableMap(copy);
    }

    /**
     * Copies a list. Unlike {@link List#copyOf}, it keeps null elements.
     */
    public static <T> List<T> ofList(List<? extends T> values) {
        return Collections.unmodifiableList(new ArrayList<>(values));
    }

    private static @Nullable Object ofJsonValue(@Nullable Object value) {
        if (value instanceof Map<?, ?> object) {
            Map<Object, Object> copy = new LinkedHashMap<>();
            object.forEach((key, nested) -> copy.put(key, ofJsonValue(nested)));
            return Collections.unmodifiableMap(copy);
        }
        if (value instanceof List<?> array) {
            List<Object> copy = new ArrayList<>(array.size());
            array.forEach(element -> copy.add(ofJsonValue(element)));
            return Collections.unmodifiableList(copy);
        }
        return value;
    }
}
