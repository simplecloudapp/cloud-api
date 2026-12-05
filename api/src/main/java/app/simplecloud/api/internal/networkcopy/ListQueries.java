package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.web.models.ModelsPersistentServerSummary;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import app.simplecloud.api.web.models.ModelsServerSummary;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * The list queries as the local copy applies them, read from queries that
 * {@link app.simplecloud.api.internal.QueryChecks} accepted.
 * A null or empty list filters nothing. Ids compare as UUIDs, so their case does not matter; names, types, states and
 * tags compare exactly. A tag filter matches an item that has any of the asked tags.
 */
final class ListQueries {

    private ListQueries() {
    }

    /**
     * A checked server query's filters and order.
     *
     * @param sortField empty for the default order
     * @param sortOrder empty, asc or desc
     */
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

        /**
         * A name, type or tag filter matches the group or the persistent server the server was started from.
         */
        boolean matches(ModelsServerSummary serverSummary,
                        @Nullable ModelsServerGroupSummary groupSummary,
                        @Nullable ModelsPersistentServerSummary persistentServerSummary) {
            return passesIdFilter(serverSummary.getServerGroupId(), groupIds)
                    && passesIdFilter(serverSummary.getPersistentServerId(), persistentServerIds)
                    && passesIdFilter(serverSummary.getServerhostId(), serverhostIds)
                    && passesValueFilter(serverSummary.getState().getValue(), stateNames)
                    && passesValueFilter(findType(groupSummary, persistentServerSummary), typeNames)
                    && passesValueFilter(serverSummary.getNumericalId(), numericalIds)
                    && passesValueFilter(findName(groupSummary, persistentServerSummary), names)
                    && passesTagFilter(findTags(groupSummary, persistentServerSummary), tags);
        }
    }

    /**
     * A checked group query's filters and limit.
     */
    record GroupListQuery(@Nullable String typeName, @Nullable String tag, @Nullable Integer limit) {

        static GroupListQuery read(GroupQuery query) {
            String typeName = query.getType() == null ? null : query.getType().name();
            return new GroupListQuery(typeName, query.getTag(), query.getLimit());
        }

        boolean matches(ModelsServerGroupSummary groupSummary) {
            boolean typeMatches = typeName == null || typeName.equals(groupSummary.getType());
            boolean tagMatches = tag == null || passesTagFilter(groupSummary.getTags(), List.of(tag));
            return typeMatches && tagMatches;
        }
    }

    /**
     * A checked persistent server query's filters and limit.
     */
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

        boolean matches(ModelsPersistentServerSummary persistentServerSummary) {
            boolean activeMatches = active == null || active.equals(persistentServerSummary.getActive());
            return activeMatches
                    && passesTagFilter(persistentServerSummary.getTags(), tags)
                    && passesIdFilter(persistentServerSummary.getServerhostId(), serverhostIds);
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

    private static @Nullable String findName(@Nullable ModelsServerGroupSummary groupSummary,
                                             @Nullable ModelsPersistentServerSummary persistentServerSummary) {
        if (groupSummary != null) {
            return groupSummary.getName();
        }
        if (persistentServerSummary != null) {
            return persistentServerSummary.getName();
        }
        return null;
    }

    private static @Nullable String findType(@Nullable ModelsServerGroupSummary groupSummary,
                                             @Nullable ModelsPersistentServerSummary persistentServerSummary) {
        if (groupSummary != null) {
            return groupSummary.getType();
        }
        if (persistentServerSummary != null) {
            return persistentServerSummary.getType();
        }
        return null;
    }

    private static @Nullable List<String> findTags(@Nullable ModelsServerGroupSummary groupSummary,
                                                   @Nullable ModelsPersistentServerSummary persistentServerSummary) {
        if (groupSummary != null) {
            return groupSummary.getTags();
        }
        if (persistentServerSummary != null) {
            return persistentServerSummary.getTags();
        }
        return null;
    }
}
