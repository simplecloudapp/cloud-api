package app.simplecloud.api.internal.query;

import app.simplecloud.api.persistentserver.PersistentServerQuery;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public record PersistentServerFilters(
        @Nullable Boolean active,
        @Nullable String serverhostId,
        @Nullable List<String> tags,
        @Nullable Integer limit
) {

    public PersistentServerFilters {
        tags = QueryChecks.copyList("tags", tags);
        QueryChecks.checkIdIfSet("serverhost id", serverhostId);
        QueryChecks.checkNames("tag", tags);
        QueryChecks.checkLimit(limit);
    }

    public static @Nullable PersistentServerFilters copyOf(@Nullable PersistentServerQuery query) {
        if (query == null) {
            return null;
        }
        return new PersistentServerFilters(query.getActive(), query.getServerhostId(), query.getTags(), query.getLimit());
    }
}
