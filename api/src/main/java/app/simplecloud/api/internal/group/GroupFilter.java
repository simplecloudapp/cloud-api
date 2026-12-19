package app.simplecloud.api.internal.group;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.web.FilterValues;
import org.jetbrains.annotations.Nullable;

/**
 * The filters of a group list read, checked and captured when the read starts, so that later changes to the
 * {@link GroupQuery} do not affect it. The query's sort settings have never reached the Controller and stay ignored.
 *
 * @param type  the type to filter by, or null for all
 * @param tag   a tag the groups must have, or null for all
 * @param limit the most groups to return, or null for all
 */
record GroupFilter(@Nullable GroupServerType type, @Nullable String tag, @Nullable Integer limit) {

    static final GroupFilter NO_FILTER = new GroupFilter(null, null, null);

    /**
     * @throws CloudApiException with {@link CloudApiException.Reason#INVALID_REQUEST} for a value the Controller
     *                           rejects or would read differently
     */
    static GroupFilter of(@Nullable GroupQuery query) {
        if (query == null) {
            return NO_FILTER;
        }
        if (query.getType() == GroupServerType.UNKNOWN_SERVER) {
            throw FilterValues.invalid("UNKNOWN_SERVER is not a server group type to filter by");
        }
        return new GroupFilter(
                query.getType(),
                query.getTag() == null ? null : FilterValues.requireName(query.getTag(), "server group tag"),
                FilterValues.requireLimit(query.getLimit())
        );
    }
}
