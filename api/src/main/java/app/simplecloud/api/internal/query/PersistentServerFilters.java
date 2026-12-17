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

    public static PersistentServerFilters copyOf(PersistentServerQuery query) {
        List<String> tags = query.getTags() == null ? null : List.copyOf(query.getTags());
        return new PersistentServerFilters(query.getActive(), query.getServerhostId(), tags, query.getLimit());
    }
}
