package app.simplecloud.api.internal.group;

import org.jetbrains.annotations.Nullable;

/**
 * A converted group config, or the reason it could not be converted.
 *
 * <p>One invalid config must not hide the group or the server that carries it. The failure is
 * therefore kept until a caller reads that config.</p>
 */
record ConvertedConfig<T>(@Nullable T config, @Nullable RuntimeException failure) {

    static <T> ConvertedConfig<T> valid(@Nullable T config) {
        return new ConvertedConfig<>(config, null);
    }

    static <T> ConvertedConfig<T> invalid(RuntimeException failure) {
        return new ConvertedConfig<>(null, failure);
    }

    @Nullable
    T getOrThrow() {
        if (failure != null) {
            throw failure;
        }
        return config;
    }
}
