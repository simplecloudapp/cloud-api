package app.simplecloud.api.internal.query;

import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.group.GroupServerType;
import org.jetbrains.annotations.Nullable;

public record GroupFilters(@Nullable GroupServerType type, @Nullable String tag, @Nullable Integer limit) {

    public static GroupFilters copyOf(GroupQuery query) {
        return new GroupFilters(query.getType(), query.getTag(), query.getLimit());
    }
}
