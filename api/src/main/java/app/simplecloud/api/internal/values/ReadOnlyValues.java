package app.simplecloud.api.internal.values;

import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ReadOnlyValues {
    private ReadOnlyValues() {
    }

    public static @Nullable Map<String, Object> copyMap(@Nullable Map<String, Object> values) {
        return values == null ? null : copyEntries(values);
    }

    public static Map<String, Object> copyMapOrEmpty(@Nullable Map<String, Object> values) {
        return values == null ? Map.of() : copyEntries(values);
    }

    public static @Nullable List<String> copyTags(@Nullable List<String> tags) {
        return tags == null ? null : tags.stream().toList();
    }

    private static <K> Map<K, Object> copyEntries(Map<K, ?> values) {
        Map<K, Object> copy = new LinkedHashMap<>();
        values.forEach((key, value) -> copy.put(key, copyValue(value)));
        return Collections.unmodifiableMap(copy);
    }

    private static @Nullable Object copyValue(@Nullable Object value) {
        if (value instanceof Map<?, ?> map) {
            return copyEntries(map);
        }
        if (value instanceof List<?> list) {
            return list.stream().map(ReadOnlyValues::copyValue).toList();
        }
        return value;
    }
}
