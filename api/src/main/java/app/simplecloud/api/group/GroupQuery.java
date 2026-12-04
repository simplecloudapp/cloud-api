package app.simplecloud.api.group;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Filters for {@link GroupApi#getAllGroups(GroupQuery)}. All filters are combined with AND. Without a limit the controller returns all groups.
 */
public class GroupQuery {
    @Nullable private GroupServerType type;

    private String tag;
    private String sortBy;
    private String sortOrder;
    private Integer limit;

    /**
     * Creates an empty query. Prefer {@link #create()}.
     */
    public GroupQuery() {}

    /**
     * Returns the type filter.
     *
     * @return the type filter, or null if not set
     */
    @Nullable public GroupServerType getType() {
        return type;
    }

    /**
     * Keeps only groups of this type.
     *
     * @param type the type to keep, or null to remove the filter
     * @return this query
     */
    public GroupQuery filterByType(@Nullable GroupServerType type) {
        this.type = type;
        return this;
    }

    /**
     * Returns the tag filter.
     *
     * @return the tag filter, or null if not set
     */
    @Nullable public String getTag() {
        return tag;
    }

    /**
     * Keeps only groups that have this tag.
     *
     * @param tag the tag to look for
     * @return this query
     */
    public GroupQuery filterByTag(String tag) {
        this.tag = tag;
        return this;
    }

    /**
     * @deprecated the controller does not support sorting groups, this value is ignored; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    @Nullable public String getSortBy() {
        return sortBy;
    }

    /**
     * @deprecated the controller does not support sorting groups, this value is ignored; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public GroupQuery sortBy(String sortBy) {
        this.sortBy = sortBy;
        return this;
    }

    /**
     * @deprecated the controller does not support sorting groups, this value is ignored; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    @Nullable public String getSortOrder() {
        return sortOrder;
    }

    /**
     * @deprecated the controller does not support sorting groups, this value is ignored; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public GroupQuery sortOrder(String sortOrder) {
        this.sortOrder = sortOrder;
        return this;
    }

    /**
     * Returns the limit.
     *
     * @return the limit, or null for no limit
     */
    @Nullable public Integer getLimit() {
        return limit;
    }

    /**
     * Sets the maximum number of groups to return. The controller rejects values outside 1 to 500.
     *
     * @param limit the maximum number of groups, or null for no limit
     * @return this query
     */
    public GroupQuery limit(Integer limit) {
        this.limit = limit;
        return this;
    }

    /**
     * Creates an empty query that matches all groups.
     *
     * @return a new query
     */
    public static GroupQuery create() {
        return new GroupQuery();
    }
}
