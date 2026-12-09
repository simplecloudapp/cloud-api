package app.simplecloud.api.group;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Filters for {@link GroupApi#getAllGroups(GroupQuery)}. All filters are combined with AND. Without a limit the controller returns all groups.
 */
public class GroupQuery {
    private @Nullable GroupServerType type;

    private @Nullable List<String> tags;
    private @Nullable String name;
    private @Nullable Boolean active;
    private @Nullable String blueprintId;
    private @Nullable String sortBy;
    private @Nullable String sortOrder;
    private @Nullable Integer limit;
    private @Nullable Integer offset;

    /**
     * Creates an empty query. Prefer {@link #create()}.
     */
    public GroupQuery() {}

    /**
     * Returns the type filter.
     *
     * @return the type filter, or null if not set
     */
    public @Nullable GroupServerType getType() {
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
     * @return the tags, or null if not set
     */
    public @Nullable List<String> getTags() {
        return tags;
    }

    /**
     * Keeps only groups that have at least one of these tags. Calling it again adds more tags.
     *
     * @param tags the tags to look for
     * @return this query
     */
    public GroupQuery filterByTags(String... tags) {
        if (this.tags == null) {
            this.tags = new ArrayList<>();
        }
        this.tags.addAll(Arrays.asList(tags));
        return this;
    }

    /**
     * @deprecated use {@link #getTags()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable String getTag() {
        return tags == null || tags.isEmpty() ? null : tags.getFirst();
    }

    /**
     * @deprecated use {@link #filterByTags(String...)}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public GroupQuery filterByTag(String tag) {
        return filterByTags(tag);
    }

    /**
     * Returns the active filter.
     *
     * @return the active filter, or null if not set
     */
    public @Nullable Boolean getActive() {
        return active;
    }

    /**
     * Keeps only active or only inactive groups. The controller doesn't start servers for inactive ones.
     *
     * @param active true for active groups, false for inactive ones
     * @return this query
     */
    public GroupQuery filterByActive(boolean active) {
        this.active = active;
        return this;
    }

    /**
     * Returns the name filter.
     *
     * @return the name, or null if not set
     */
    public @Nullable String getName() {
        return name;
    }

    /**
     * Keeps only groups with this name.
     *
     * @param name the name to look for
     * @return this query
     */
    public GroupQuery filterByName(String name) {
        this.name = name;
        return this;
    }

    /**
     * Returns the blueprint filter.
     *
     * @return the blueprint ID, or null if not set
     */
    public @Nullable String getBlueprintId() {
        return blueprintId;
    }

    /**
     * Keeps only groups that use this blueprint.
     *
     * @param blueprintId the blueprint ID
     * @return this query
     */
    public GroupQuery filterByBlueprintId(String blueprintId) {
        this.blueprintId = blueprintId;
        return this;
    }

    /**
     * Returns the offset.
     *
     * @return the number of groups to skip, or null if not set
     */
    public @Nullable Integer getOffset() {
        return offset;
    }

    /**
     * Skips the first groups. Needs a {@link #limit} to page through the results.
     *
     * @param offset the number of groups to skip
     * @return this query
     */
    public GroupQuery offset(int offset) {
        this.offset = offset;
        return this;
    }

    /**
     * @deprecated the controller does not support sorting groups, this value is ignored; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable String getSortBy() {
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
    public @Nullable String getSortOrder() {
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
    public @Nullable Integer getLimit() {
        return limit;
    }

    /**
     * Sets the maximum number of groups to return. The controller rejects values outside 1 to 500.
     *
     * @param limit the maximum number of groups
     * @return this query
     */
    public GroupQuery limit(int limit) {
        this.limit = limit;
        return this;
    }

    /**
     * @deprecated use {@link #limit(int)}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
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
