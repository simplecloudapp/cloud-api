package app.simplecloud.api.internal;

import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.web.ApiErrors;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.ServerState;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The rules of the list queries and of the lookups by name. A read checks its query or name before it picks the local
 * copy or the controller, so both refuse the same reads. A check changes nothing in the query, and a null query passes.
 *
 * <p>Each check throws a {@link app.simplecloud.api.CloudApiException} with reason {@code INVALID_REQUEST} for the
 * first broken rule.
 */
public final class QueryChecks {
    private static final int LARGEST_LIMIT = 500;
    private static final Set<String> SERVER_SORT_FIELDS = Set.of("created_at", "updated_at", "numerical_id", "state");
    private static final Set<String> SORT_ORDERS = Set.of("asc", "desc");

    private QueryChecks() {
    }

    public static void checkServerQuery(@Nullable ServerQuery query) {
        if (query == null) {
            return;
        }
        checkNoNulls("group ids", query.getServerGroupIds());
        checkNoNulls("group names", query.getServerGroupNames());
        checkNoNulls("group tags", query.getServerGroupTags());
        checkNoNulls("states", query.getStates());
        checkNoNulls("group types", query.getServerGroupTypes());
        checkNoNulls("numerical ids", query.getNumericalIds());
        checkIds("group id", query.getServerGroupIds());
        checkIdIfSet("persistent server id", query.getPersistentServerId());
        checkIdIfSet("serverhost id", query.getServerhostId());
        checkNames("group name", query.getServerGroupNames());
        checkNames("group tag", query.getServerGroupTags());
        checkStates(query.getStates());
        checkTypes(query.getServerGroupTypes());
        checkSortField(query.getSortBy());
        checkSortOrder(query.getSortOrder());
    }

    public static void checkGroupQuery(@Nullable GroupQuery query) {
        if (query == null) {
            return;
        }
        if (query.getTag() != null) {
            checkName("group tag", query.getTag());
        }
        if (query.getType() != null) {
            checkTypes(List.of(query.getType()));
        }
        checkLimit(query.getLimit());
    }

    public static void checkPersistentServerQuery(@Nullable PersistentServerQuery query) {
        if (query == null) {
            return;
        }
        checkNoNulls("tags", query.getTags());
        checkIdIfSet("serverhost id", query.getServerhostId());
        checkNames("tag", query.getTags());
        checkLimit(query.getLimit());
    }

    public static void checkGroupName(@Nullable String groupName) {
        checkName("group name", groupName);
    }

    public static void checkPersistentServerName(@Nullable String persistentServerName) {
        checkName("persistent server name", persistentServerName);
    }

    // A null in a list would make the local copy's filter throw instead of refusing the query.
    private static void checkNoNulls(String listKind, @Nullable List<?> values) {
        if (values != null && values.contains(null)) {
            throw ApiErrors.invalidRequest(listKind + " must not contain null");
        }
    }

    private static void checkIds(String idKind, @Nullable List<String> ids) {
        if (ids == null) {
            return;
        }
        for (String id : ids) {
            checkId(idKind, id);
        }
    }

    private static void checkIdIfSet(String idKind, @Nullable String id) {
        if (id != null) {
            checkId(idKind, id);
        }
    }

    // UUID.fromString also reads short forms such as 1-2-3-4-5, which the written-back text then differs from.
    private static void checkId(String idKind, String id) {
        boolean isUsualUuidForm;
        try {
            isUsualUuidForm = UUID.fromString(id).toString().equalsIgnoreCase(id);
        } catch (IllegalArgumentException notAUuid) {
            isUsualUuidForm = false;
        }
        if (!isUsualUuidForm) {
            throw ApiErrors.invalidRequest(idKind + " \"" + id + "\" is not a UUID such as 123e4567-e89b-12d3-a456-426614174000");
        }
    }

    private static void checkNames(String nameKind, @Nullable List<String> names) {
        if (names == null) {
            return;
        }
        for (String name : names) {
            if (name != null && name.contains(",")) {
                throw ApiErrors.invalidRequest(nameKind + " \"" + name + "\" contains a comma; pass several " + nameKind + "s as separate values");
            }
            checkName(nameKind, name);
        }
    }

    private static void checkName(String nameKind, @Nullable String name) {
        if (name == null || name.isBlank()) {
            throw ApiErrors.invalidRequest(nameKind + " must not be blank");
        }
        if (name.contains(",")) {
            throw ApiErrors.invalidRequest(nameKind + " \"" + name + "\" contains a comma");
        }
        if (isSpaceOrControl(name.codePointAt(0)) || isSpaceOrControl(name.codePointBefore(name.length()))) {
            throw ApiErrors.invalidRequest(nameKind + " \"" + name + "\" starts or ends with whitespace or a control character");
        }
    }

    // isWhitespace leaves out the no-break spaces, which isSpaceChar counts, and U+0085, which isISOControl counts.
    private static boolean isSpaceOrControl(int codePoint) {
        return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint) || Character.isISOControl(codePoint);
    }

    // The placeholders stand for values this library does not know, so no item has them.
    private static void checkStates(@Nullable List<ServerState> states) {
        if (states != null && states.contains(ServerState.UNKNOWN_STATE)) {
            throw ApiErrors.invalidRequest("state UNKNOWN_STATE cannot be filtered by; use a known state");
        }
    }

    private static void checkTypes(@Nullable List<GroupServerType> types) {
        if (types != null && types.contains(GroupServerType.UNKNOWN_SERVER)) {
            throw ApiErrors.invalidRequest("type UNKNOWN_SERVER cannot be filtered by; use SERVER or PROXY");
        }
    }

    private static void checkLimit(@Nullable Integer limit) {
        if (limit != null && (limit < 1 || limit > LARGEST_LIMIT)) {
            throw ApiErrors.invalidRequest("limit must be between 1 and " + LARGEST_LIMIT + ", not " + limit);
        }
    }

    private static void checkSortField(@Nullable String sortField) {
        if (sortField != null && !SERVER_SORT_FIELDS.contains(sortField)) {
            throw ApiErrors.invalidRequest("sort field \"" + sortField + "\" is unknown; use created_at, updated_at, numerical_id or state");
        }
    }

    private static void checkSortOrder(@Nullable String sortOrder) {
        if (sortOrder != null && !SORT_ORDERS.contains(sortOrder)) {
            throw ApiErrors.invalidRequest("sort order \"" + sortOrder + "\" is unknown; use asc or desc");
        }
    }
}
