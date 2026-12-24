package app.simplecloud.api.group;

import org.jetbrains.annotations.Nullable;

/**
 * Query parameters for filtering group lists.
 *
 * <p>A read with a query that breaks a rule of a builder method fails with a
 * {@link app.simplecloud.api.CloudApiException} ({@link app.simplecloud.api.CloudApiException.Reason#INVALID_REQUEST}).
 */
public class GroupQuery {
    @Nullable
    private GroupServerType type;
    private String tag;
    private String sortBy;
    private String sortOrder;
    private Integer limit;

    public GroupQuery() {
    }

    @Nullable
    public GroupServerType getType() {
        return type;
    }

    /**
     * Filter by one type. {@link GroupServerType#UNKNOWN_SERVER} is not allowed. Null removes the type filter.
     *
     * @param type the type to filter by
     * @return this query for chaining
     */
    public GroupQuery filterByType(@Nullable GroupServerType type) {
        this.type = type;
        return this;
    }

    @Nullable
    public String getTag() {
        return tag;
    }

    /**
     * Filter by one tag.
     * The tag must be nonblank and contain no comma or NUL (U+0000). Whitespace and control characters
     * are invalid at either end. Null removes the tag filter.
     *
     * @param tag the tag to filter by
     * @return this query for chaining
     */
    public GroupQuery filterByTag(String tag) {
        this.tag = tag;
        return this;
    }

    @Nullable
    public String getSortBy() {
        return sortBy;
    }

    /** Has no effect. The controller does not sort groups. */
    public GroupQuery sortBy(String sortBy) {
        this.sortBy = sortBy;
        return this;
    }

    @Nullable
    public String getSortOrder() {
        return sortOrder;
    }

    /** Has no effect. The controller does not sort groups. */
    public GroupQuery sortOrder(String sortOrder) {
        this.sortOrder = sortOrder;
        return this;
    }

    @Nullable
    public Integer getLimit() {
        return limit;
    }

    /**
     * Limit the number of results to a number from 1 to 500. Null removes the limit.
     *
     * @param limit maximum number of results to return
     * @return this query for chaining
     */
    public GroupQuery limit(Integer limit) {
        this.limit = limit;
        return this;
    }

    public static GroupQuery create() {
        return new GroupQuery();
    }
}