package app.simplecloud.api.internal.query;

import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.group.GroupServerType;
import org.jetbrains.annotations.Nullable;

public record GroupFilters(@Nullable GroupServerType type, @Nullable String tag, @Nullable Integer limit) {

    public GroupFilters {
        QueryChecks.checkGroupTagIfSet(tag);
        QueryChecks.checkType(type);
        QueryChecks.checkLimit(limit);
    }

    public static @Nullable GroupFilters copyOf(@Nullable GroupQuery query) {
        if (query == null) {
            return null;
        }
        return new GroupFilters(query.getType(), query.getTag(), query.getLimit());
    }
}
