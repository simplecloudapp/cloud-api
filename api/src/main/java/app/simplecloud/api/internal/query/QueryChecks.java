package app.simplecloud.api.internal.query;

import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.web.ApiErrors;
import app.simplecloud.api.internal.web.Identifiers;
import app.simplecloud.api.server.ServerState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

public final class QueryChecks {
    private static final int LARGEST_LIMIT = 500;
    private static final Set<String> SERVER_SORT_FIELDS = Set.of("created_at", "updated_at", "numerical_id", "state");
    private static final Set<String> SORT_ORDERS = Set.of("asc", "desc");

    private QueryChecks() {
    }

    public static void checkGroupName(@Nullable String groupName) {
        checkName("group name", groupName, "");
    }

    public static void checkPersistentServerName(@Nullable String persistentServerName) {
        checkName("persistent server name", persistentServerName, "");
    }

    static <T> @Nullable List<T> copyList(String listKind, @Nullable List<T> values) {
        if (values == null) {
            return null;
        }
        List<T> copy = new ArrayList<>(values);
        if (copy.contains(null)) {
            throw ApiErrors.invalidRequest(listKind + " must not contain null");
        }
        return Collections.unmodifiableList(copy);
    }

    static void checkIds(String idKind, @Nullable List<String> ids) {
        if (ids == null) {
            return;
        }
        for (String id : ids) {
            checkId(idKind, id);
        }
    }

    static void checkIdIfSet(String idKind, @Nullable String id) {
        if (id != null) {
            checkId(idKind, id);
        }
    }

    private static void checkId(String idKind, String id) {
        if (!Identifiers.isUuid(id)) {
            throw ApiErrors.invalidRequest(idKind + " \"" + id + "\" is not a UUID such as 123e4567-e89b-12d3-a456-426614174000");
        }
    }

    static void checkGroupTagIfSet(@Nullable String tag) {
        if (tag != null) {
            checkName("group tag", tag, "");
        }
    }

    static void checkNames(String nameKind, @Nullable List<String> names) {
        if (names == null) {
            return;
        }
        for (String name : names) {
            checkName(nameKind, name, "; pass several " + nameKind + "s as separate values");
        }
    }

    private static void checkName(String nameKind, @Nullable String name, String commaHint) {
        if (name == null || name.isBlank()) {
            throw ApiErrors.invalidRequest(nameKind + " must not be blank");
        }
        if (name.indexOf('\0') >= 0) {
            throw ApiErrors.invalidRequest(nameKind + " must not contain NUL (U+0000)");
        }
        if (name.contains(",")) {
            throw ApiErrors.invalidRequest(nameKind + " \"" + name + "\" contains a comma" + commaHint);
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
    static void checkStates(@Nullable List<ServerState> states) {
        if (states != null && states.contains(ServerState.UNKNOWN_STATE)) {
            throw ApiErrors.invalidRequest("state UNKNOWN_STATE cannot be filtered by; use a known state");
        }
    }

    static void checkTypes(@Nullable List<GroupServerType> types) {
        if (types == null) {
            return;
        }
        for (GroupServerType type : types) {
            checkType(type);
        }
    }

    static void checkType(@Nullable GroupServerType type) {
        if (type == GroupServerType.UNKNOWN_SERVER) {
            throw ApiErrors.invalidRequest("type UNKNOWN_SERVER cannot be filtered by; use SERVER or PROXY");
        }
    }

    static void checkLimit(@Nullable Integer limit) {
        if (limit != null && (limit < 1 || limit > LARGEST_LIMIT)) {
            throw ApiErrors.invalidRequest("limit must be between 1 and " + LARGEST_LIMIT + ", not " + limit);
        }
    }

    static void checkSortField(@Nullable String sortField) {
        if (sortField != null && !SERVER_SORT_FIELDS.contains(sortField)) {
            throw ApiErrors.invalidRequest("sort field \"" + sortField + "\" is unknown; use created_at, updated_at, numerical_id or state");
        }
    }

    static void checkSortOrder(@Nullable String sortOrder) {
        if (sortOrder != null && !SORT_ORDERS.contains(sortOrder)) {
            throw ApiErrors.invalidRequest("sort order \"" + sortOrder + "\" is unknown; use asc or desc");
        }
    }
}
