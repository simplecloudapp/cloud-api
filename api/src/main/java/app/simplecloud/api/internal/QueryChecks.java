package app.simplecloud.api.internal;

import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.internal.web.ApiErrors;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.server.ServerQuery;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The rules of the list queries. A read checks its query before it picks the local copy or the controller, so both
 * refuse the same queries. A check changes nothing in the query, and a null query passes.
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
        checkIds("group id", query.getServerGroupIds());
        checkIdIfSet("persistent server id", query.getPersistentServerId());
        checkIdIfSet("serverhost id", query.getServerhostId());
        checkSortField(query.getSortBy());
        checkSortOrder(query.getSortOrder());
    }

    public static void checkGroupQuery(@Nullable GroupQuery query) {
        if (query == null) {
            return;
        }
        checkLimit(query.getLimit());
    }

    public static void checkPersistentServerQuery(@Nullable PersistentServerQuery query) {
        if (query == null) {
            return;
        }
        checkIdIfSet("serverhost id", query.getServerhostId());
        checkLimit(query.getLimit());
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
    private static void checkId(String idKind, @Nullable String id) {
        boolean isUsualUuidForm;
        try {
            isUsualUuidForm = id != null && UUID.fromString(id).toString().equalsIgnoreCase(id);
        } catch (IllegalArgumentException notAUuid) {
            isUsualUuidForm = false;
        }
        if (!isUsualUuidForm) {
            throw ApiErrors.invalidRequest(idKind + " \"" + id + "\" is not a UUID such as 123e4567-e89b-12d3-a456-426614174000");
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
