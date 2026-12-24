package app.simplecloud.api.internal.group;

import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/** A value, or the exception that was thrown while creating it. The exception reaches whoever reads the value. */
final class ValueOrFailure<T> {

    private final @Nullable T value;
    private final @Nullable RuntimeException failure;

    private ValueOrFailure(@Nullable T value, @Nullable RuntimeException failure) {
        this.value = value;
        this.failure = failure;
    }

    static <T> ValueOrFailure<T> capture(Supplier<@Nullable T> supplier) {
        try {
            return new ValueOrFailure<>(supplier.get(), null);
        } catch (RuntimeException failure) {
            return new ValueOrFailure<>(null, failure);
        }
    }

    @Nullable T getOrThrow() {
        if (failure != null) {
            throw failure;
        }
        return value;
    }
}
