package app.simplecloud.api.persistentserver;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * Filters for listing persistent servers. All filters are combined with AND. Without a limit the controller returns all persistent servers.
 */
public class PersistentServerQuery {
    private List<String> tags;
    private Boolean active;
    private String serverhostId;
    private Integer limit;

    /**
     * Creates an empty query. Prefer {@link #create()}.
     */
    public PersistentServerQuery() {}

    /**
     * Returns the tag filter.
     *
     * @return the tags, or null if not set
     */
    @Nullable public List<String> getTags() {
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
    @Nullable public Boolean getActive() {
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
    @Nullable public String getServerhostId() {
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
     * Returns the limit.
     *
     * @return the limit, or null for no limit
     */
    @Nullable public Integer getLimit() {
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
