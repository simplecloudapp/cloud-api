package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.base.ServerBase;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.internal.server.ServerImpl;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.server.ServerQuery;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

// QueryChecks validates these inputs before the API chooses between HTTP and the copy.
final class ListQueries {

    private ListQueries() {
    }

    record ServerListQuery(List<UUID> groupIds,
                           List<UUID> persistentServerIds,
                           List<UUID> serverhostIds,
                           List<String> stateNames,
                           List<String> typeNames,
                           List<Integer> numericalIds,
                           List<String> names,
                           List<String> tags,
                           String sortField,
                           String sortOrder) {

        static ServerListQuery read(ServerQuery query) {
            return new ServerListQuery(
                    parseIds(query.getServerGroupIds()),
                    parseIdIfSet(query.getPersistentServerId()),
                    parseIdIfSet(query.getServerhostId()),
                    listEnumNames(query.getStates()),
                    listEnumNames(query.getServerGroupTypes()),
                    copyOrEmpty(query.getNumericalIds()),
                    copyOrEmpty(query.getServerGroupNames()),
                    copyOrEmpty(query.getServerGroupTags()),
                    Objects.requireNonNullElse(query.getSortBy(), ""),
                    Objects.requireNonNullElse(query.getSortOrder(), "")
            );
        }

        boolean matches(ServerImpl server) {
            return passesIdFilter(server.getServerGroupId(), groupIds)
                    && passesIdFilter(server.getPersistentServerId(), persistentServerIds)
                    && passesIdFilter(server.getServerhostIdOrNull(), serverhostIds)
                    && passesValueFilter(server.getState().name(), stateNames)
                    && passesValueFilter(server.getNumericalId(), numericalIds)
                    && matchesBase(server.getServerBaseOrNull());
        }

        private boolean matchesBase(@Nullable ServerBase base) {
            if (base == null) {
                return typeNames.isEmpty() && names.isEmpty() && tags.isEmpty();
            }
            return (typeNames.isEmpty() || typeNames.contains(base.getType().name()))
                    && passesValueFilter(base.getName(), names)
                    && passesTagFilter(base.getTags(), tags);
        }
    }

    record GroupListQuery(@Nullable String typeName, @Nullable String tag, @Nullable Integer limit) {

        static GroupListQuery read(GroupQuery query) {
            String typeName = query.getType() == null ? null : query.getType().name();
            return new GroupListQuery(typeName, query.getTag(), query.getLimit());
        }

        boolean matches(Group group) {
            boolean typeMatches = typeName == null || typeName.equals(group.getType().name());
            boolean tagMatches = tag == null || passesTagFilter(group.getTags(), List.of(tag));
            return typeMatches && tagMatches;
        }
    }

    record PersistentServerListQuery(List<String> tags,
                                     @Nullable Boolean active,
                                     List<UUID> serverhostIds,
                                     @Nullable Integer limit) {

        static PersistentServerListQuery read(PersistentServerQuery query) {
            return new PersistentServerListQuery(
                    copyOrEmpty(query.getTags()),
                    query.getActive(),
                    parseIdIfSet(query.getServerhostId()),
                    query.getLimit()
            );
        }

        boolean matches(PersistentServer persistentServer) {
            boolean activeMatches = active == null || active.equals(persistentServer.isActive());
            return activeMatches
                    && passesTagFilter(persistentServer.getTags(), tags)
                    && passesIdFilter(persistentServer.getServerhostId(), serverhostIds);
        }
    }

    private static <T> List<T> copyOrEmpty(@Nullable List<T> values) {
        return values == null ? List.of() : List.copyOf(values);
    }

    private static List<UUID> parseIds(@Nullable List<String> ids) {
        if (ids == null) {
            return List.of();
        }
        List<UUID> parsedIds = new ArrayList<>(ids.size());
        for (String id : ids) {
            parsedIds.add(UUID.fromString(id));
        }
        return List.copyOf(parsedIds);
    }

    private static List<UUID> parseIdIfSet(@Nullable String id) {
        return id == null ? List.of() : List.of(UUID.fromString(id));
    }

    private static List<String> listEnumNames(@Nullable List<? extends Enum<?>> values) {
        if (values == null) {
            return List.of();
        }
        List<String> names = new ArrayList<>(values.size());
        for (Enum<?> value : values) {
            names.add(value.name());
        }
        return List.copyOf(names);
    }

    private static boolean passesValueFilter(@Nullable Object value, List<?> askedValues) {
        return askedValues.isEmpty() || askedValues.contains(value);
    }

    private static boolean passesIdFilter(@Nullable String id, List<UUID> askedIds) {
        if (askedIds.isEmpty()) {
            return true;
        }
        return id != null && askedIds.contains(UUID.fromString(id));
    }

    private static boolean passesTagFilter(@Nullable List<String> tags, List<String> askedTags) {
        if (askedTags.isEmpty()) {
            return true;
        }
        for (String askedTag : askedTags) {
            if (tags != null && tags.contains(askedTag)) {
                return true;
            }
        }
        return false;
    }
}
