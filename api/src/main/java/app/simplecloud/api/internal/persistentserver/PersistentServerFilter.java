package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.internal.web.FilterValues;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The filters of a persistent server list read, checked and captured when the read starts, so that later changes to
 * the {@link PersistentServerQuery} do not affect it.
 *
 * @param tags         the persistent servers must have one of these tags, or any tags if empty
 * @param active       the activity to filter by, or null for all
 * @param serverhostId the serverhost to filter by, in lower case, or null for all
 * @param limit        the most persistent servers to return, or null for all
 */
record PersistentServerFilter(
        List<String> tags,
        @Nullable Boolean active,
        @Nullable String serverhostId,
        @Nullable Integer limit
) {

    static final PersistentServerFilter NO_FILTER = new PersistentServerFilter(List.of(), null, null, null);

    /**
     * @throws CloudApiException with {@link CloudApiException.Reason#INVALID_REQUEST} for a value the Controller
     *                           rejects or would read differently
     */
    static PersistentServerFilter of(@Nullable PersistentServerQuery query) {
        if (query == null) {
            return NO_FILTER;
        }
        return new PersistentServerFilter(
                FilterValues.requireNames(query.getTags(), "persistent server tag"),
                query.getActive(),
                query.getServerhostId() == null ? null
                        : FilterValues.requireUuid(query.getServerhostId(), "serverhost ID"),
                FilterValues.requireLimit(query.getLimit())
        );
    }
}
