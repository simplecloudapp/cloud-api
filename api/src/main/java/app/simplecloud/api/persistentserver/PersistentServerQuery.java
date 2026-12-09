package app.simplecloud.api.persistentserver;

import app.simplecloud.api.group.GroupServerType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Filters for listing persistent servers. All filters are combined with AND. Without a limit the controller returns all persistent servers.
 */
public class PersistentServerQuery {
    private @Nullable List<String> tags;
    private @Nullable Boolean active;
    private @Nullable String serverhostId;

    private @Nullable GroupServerType type;

    private @Nullable String name;
    private @Nullable String blueprintId;
    private @Nullable Integer limit;
    private @Nullable Integer offset;

    /**
     * Creates an empty query. Prefer {@link #create()}.
     */
    public PersistentServerQuery() {}

    /**
     * Returns the tag filter.
     *
     * @return the tags, or null if not set
     */
    public @Nullable List<String> getTags() {
        return tags;
    }

    /**
     * Keeps only persistent servers that have at least one of these tags. Calling it again adds more tags.
     *
     * @param tags the tags to look for
     * @return this query
     */
    public PersistentServerQuery filterByTags(String... tags) {
        if (this.tags == null) {
            this.tags = new ArrayList<>();
        }
        this.tags.addAll(Arrays.asList(tags));
        return this;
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
     * Keeps only active or only inactive persistent servers. The controller doesn't start inactive ones.
     *
     * @param active true for active persistent servers, false for inactive ones
     * @return this query
     */
    public PersistentServerQuery filterByActive(boolean active) {
        this.active = active;
        return this;
    }

    /**
     * Returns the serverhost filter.
     *
     * @return the serverhost ID, or null if not set
     */
    public @Nullable String getServerhostId() {
        return serverhostId;
    }

    /**
     * Keeps only persistent servers bound to this serverhost.
     *
     * @param serverhostId the serverhost ID
     * @return this query
     */
    public PersistentServerQuery filterByServerhostId(String serverhostId) {
        this.serverhostId = serverhostId;
        return this;
    }

    /**
     * Returns the type filter.
     *
     * @return the type filter, or null if not set
     */
    public @Nullable GroupServerType getType() {
        return type;
    }

    /**
     * Keeps only persistent servers of this type.
     *
     * @param type the type to keep, or null to remove the filter
     * @return this query
     */
    public PersistentServerQuery filterByType(@Nullable GroupServerType type) {
        this.type = type;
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
     * Keeps only persistent servers with this name.
     *
     * @param name the name to look for
     * @return this query
     */
    public PersistentServerQuery filterByName(String name) {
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
     * Keeps only persistent servers that use this blueprint.
     *
     * @param blueprintId the blueprint ID
     * @return this query
     */
    public PersistentServerQuery filterByBlueprintId(String blueprintId) {
        this.blueprintId = blueprintId;
        return this;
    }

    /**
     * Returns the offset.
     *
     * @return the number of persistent servers to skip, or null if not set
     */
    public @Nullable Integer getOffset() {
        return offset;
    }

    /**
     * Skips the first persistent servers. Needs a {@link #limit} to page through the results.
     *
     * @param offset the number of persistent servers to skip
     * @return this query
     */
    public PersistentServerQuery offset(int offset) {
        this.offset = offset;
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
     * Sets the maximum number of persistent servers to return. The controller rejects values outside 1 to 500.
     *
     * @param limit the maximum number of persistent servers
     * @return this query
     */
    public PersistentServerQuery limit(int limit) {
        this.limit = limit;
        return this;
    }

    /**
     * Creates an empty query that matches all persistent servers.
     *
     * @return a new query
     */
    public static PersistentServerQuery create() {
        return new PersistentServerQuery();
    }
}
