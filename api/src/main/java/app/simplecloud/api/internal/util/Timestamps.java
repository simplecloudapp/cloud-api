package app.simplecloud.api.internal.util;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import org.jetbrains.annotations.Nullable;

public final class Timestamps {

    private Timestamps() {}

    public static @Nullable Instant parse(@Nullable String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value.trim());
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    public static @Nullable String format(@Nullable Instant value) {
        return value == null ? null : value.toString();
    }
}
