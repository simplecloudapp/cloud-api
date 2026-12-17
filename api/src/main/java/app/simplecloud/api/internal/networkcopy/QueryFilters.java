package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.base.ServerBase;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.model.ServerImpl;
import app.simplecloud.api.internal.query.GroupFilters;
import app.simplecloud.api.internal.query.PersistentServerFilters;
import app.simplecloud.api.internal.query.ServerFilters;
import app.simplecloud.api.persistentserver.PersistentServer;
import org.jetbrains.annotations.Nullable;

import java.util.List;

final class QueryFilters {
    private QueryFilters() {
    }

    static boolean matches(ServerImpl server, ServerFilters filters) {
        return matchesGroupId(server.getServerGroupId(), filters.serverGroupIds())
                && matchesId(server.getPersistentServerId(), filters.persistentServerId())
                && matchesId(server.getServerhostIdOrNull(), filters.serverhostId())
                && matchesAny(server.getState(), filters.states())
                && matchesAny(server.getNumericalId(), filters.numericalIds())
                && matchesServerBase(server.getServerBaseOrNull(), filters);
    }

    private static boolean matchesServerBase(@Nullable ServerBase base, ServerFilters filters) {
        if (base == null) {
            return isEmpty(filters.serverGroupTypes())
                    && isEmpty(filters.serverGroupNames())
                    && isEmpty(filters.serverGroupTags());
        }
        List<GroupServerType> types = filters.serverGroupTypes();
        boolean typeMatches = types == null || types.isEmpty() || types.contains(base.getType());
        return typeMatches
                && matchesAny(base.getName(), filters.serverGroupNames())
                && matchesAnyTag(base.getTags(), filters.serverGroupTags());
    }

    static boolean matches(Group group, GroupFilters filters) {
        boolean typeMatches = filters.type() == null || filters.type() == group.getType();
        String tag = filters.tag();
        boolean tagMatches = tag == null || hasTag(group.getTags(), tag);
        return typeMatches && tagMatches;
    }

    static boolean matches(PersistentServer server, PersistentServerFilters filters) {
        Boolean active = filters.active();
        return (active == null || active.equals(server.isActive()))
                && matchesAnyTag(server.getTags(), filters.tags())
                && matchesId(server.getServerhostId(), filters.serverhostId());
    }

    private static boolean matchesGroupId(@Nullable String id, @Nullable List<String> groupIds) {
        if (groupIds == null || groupIds.isEmpty()) {
            return true;
        }
        for (String groupId : groupIds) {
            if (groupId.equalsIgnoreCase(id)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesId(@Nullable String id, @Nullable String filter) {
        return filter == null || filter.equalsIgnoreCase(id);
    }

    private static <T> boolean matchesAny(T value, @Nullable List<T> filter) {
        return filter == null || filter.isEmpty() || filter.contains(value);
    }

    private static boolean matchesAnyTag(@Nullable List<String> tags, @Nullable List<String> filter) {
        if (filter == null || filter.isEmpty()) {
            return true;
        }
        for (String tag : filter) {
            if (hasTag(tags, tag)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasTag(@Nullable List<String> tags, String tag) {
        return tags != null && tags.contains(tag);
    }

    private static boolean isEmpty(@Nullable List<?> values) {
        return values == null || values.isEmpty();
    }
}
