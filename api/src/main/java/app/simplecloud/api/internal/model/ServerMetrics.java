package app.simplecloud.api.internal.model;

import org.jetbrains.annotations.Nullable;

public record ServerMetrics(
        @Nullable Integer playerCount,
        @Nullable Double cpuUsage,
        @Nullable Double memoryUsage,
        @Nullable String lastActivity
) {
}
