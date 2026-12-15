package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.base.ServerBase;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.server.ServerImpl;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.server.ServerQuery;
import org.jetbrains.annotations.Nullable;

import java.util.List;

final class QueryFilters {
    private QueryFilters() {
    }

    static boolean matches(ServerImpl server, ServerQuery query) {
        return matchesGroupId(server.getServerGroupId(), query.getServerGroupIds())
                && matchesId(server.getPersistentServerId(), query.getPersistentServerId())
                && matchesId(server.getServerhostIdOrNull(), query.getServerhostId())
                && matchesAny(server.getState(), query.getStates())
                && matchesAny(server.getNumericalId(), query.getNumericalIds())
                && matchesServerBase(server.getServerBaseOrNull(), query);
    }

    private static boolean matchesServerBase(@Nullable ServerBase base, ServerQuery query) {
        if (base == null) {
            return isEmpty(query.getServerGroupTypes())
                    && isEmpty(query.getServerGroupNames())
                    && isEmpty(query.getServerGroupTags());
        }
        List<GroupServerType> types = query.getServerGroupTypes();
        boolean typeMatches = types == null || types.isEmpty() || types.contains(base.getType());
        return typeMatches
                && matchesAny(base.getName(), query.getServerGroupNames())
                && matchesAnyTag(base.getTags(), query.getServerGroupTags());
    }

    static boolean matches(Group group, GroupQuery query) {
        boolean typeMatches = query.getType() == null || query.getType() == group.getType();
        String tag = query.getTag();
        boolean tagMatches = tag == null || hasTag(group.getTags(), tag);
        return typeMatches && tagMatches;
    }

    static boolean matches(PersistentServer server, PersistentServerQuery query) {
        Boolean active = query.getActive();
        return (active == null || active.equals(server.isActive()))
                && matchesAnyTag(server.getTags(), query.getTags())
                && matchesId(server.getServerhostId(), query.getServerhostId());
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
