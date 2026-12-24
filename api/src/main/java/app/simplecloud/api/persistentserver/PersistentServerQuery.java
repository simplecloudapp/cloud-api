package app.simplecloud.api.persistentserver;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Query parameters for filtering persistent server lists.
 *
 * <p>A read with a query that breaks a rule of a builder method fails with a
 * {@link app.simplecloud.api.CloudApiException} ({@link app.simplecloud.api.CloudApiException.Reason#INVALID_REQUEST}).
 */
public class PersistentServerQuery {
    private List<String> tags;
    private Boolean active;
    private String serverhostId;
    private Integer limit;

    public PersistentServerQuery() {
    }

    /** Returns a read-only view of the tag filter, or {@code null} if unset. */
    @Nullable
    public List<String> getTags() {
        return tags == null ? null : Collections.unmodifiableList(tags);
    }

    /**
     * Filter by one or more tags (matches if any tag matches).
     * Each tag must be nonblank and contain no comma or NUL (U+0000). Whitespace and control characters
     * are invalid at either end.
     *
     * @param tags the tags to filter by
     * @return this query for chaining
     */
    public PersistentServerQuery filterByTags(String... tags) {
        if (this.tags == null) {
            this.tags = new ArrayList<>();
        }
        this.tags.addAll(Arrays.asList(tags));
        return this;
    }

    @Nullable
    public Boolean getActive() {
        return active;
    }

    /**
     * Filter by active status.
     *
     * @param active whether to filter for active persistent servers
     * @return this query for chaining
     */
    public PersistentServerQuery filterByActive(boolean active) {
        this.active = active;
        return this;
    }

    @Nullable
    public String getServerhostId() {
        return serverhostId;
    }

    /**
     * Filter by serverhost ID. The ID is a UUID in its usual 36-character form, such as
     * {@code 0a7d1b2c-3e4f-4a5b-8c6d-7e8f9a0b1c2d}, in lower or upper case.
     *
     * @param serverhostId the serverhost ID to filter by
     * @return this query for chaining
     */
    public PersistentServerQuery filterByServerhostId(String serverhostId) {
        this.serverhostId = serverhostId;
        return this;
    }

    @Nullable
    public Integer getLimit() {
        return limit;
    }

    /**
     * Limit the number of results to a number from 1 to 500.
     *
     * @param limit maximum number of results to return
     * @return this query for chaining
     */
    public PersistentServerQuery limit(int limit) {
        this.limit = limit;
        return this;
    }

    /**
     * Creates a new empty persistent server query.
     *
     * @return a new PersistentServerQuery instance
     */
    public static PersistentServerQuery create() {
        return new PersistentServerQuery();
    }
}
