package app.simplecloud.api.internal.model;

import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.values.ReadOnlyValues;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Map;

public record ServerSettings(
        String name,
        String type,
        @Nullable Integer minMemory,
        @Nullable Integer maxMemory,
        @Nullable Integer maxPlayers,
        @Nullable Boolean active,
        @Nullable Integer priority,
        @Nullable List<String> tags,
        @Nullable Map<String, Object> properties,
        ServerConfigs configs,
        String createdAt,
        String updatedAt
) {
    public ServerSettings {
        tags = ReadOnlyValues.copyTags(tags);
        properties = ReadOnlyValues.copyMap(properties);
    }

    public static ServerSettings embeddedGroup(String name, String type, List<String> tags,
                                               Map<String, Object> properties, ServerConfigs configs,
                                               String createdAt, String updatedAt) {
        return new ServerSettings(name, type, null, null, null, null, null,
                tags, properties, configs, createdAt, updatedAt);
    }

    GroupServerType requireType(String entity) {
        if (type == null) {
            throw new IllegalStateException(entity + " type is null");
        }
        try {
            return GroupServerType.valueOf(type);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Invalid " + entity.toLowerCase(Locale.ROOT) + " type: " + type, e);
        }
    }

    static String require(String value, String field) {
        if (value == null) {
            throw new IllegalStateException(field + " is null");
        }
        return value;
    }
}
