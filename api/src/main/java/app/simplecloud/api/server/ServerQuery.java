package app.simplecloud.api.server;

import app.simplecloud.api.group.GroupServerType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Filters and sorting for {@link ServerApi#getAllServers(ServerQuery)}. Different filters are combined with AND,
 * the values of one filter with OR.
 *
 * <pre>{@code
 * ServerQuery query = ServerQuery.create()
 *         .filterByServerGroupName("lobby")
 *         .filterByState(ServerState.AVAILABLE, ServerState.INGAME)
 *         .sortBy(ServerQuery.SortField.NUMERICAL_ID);
 * }</pre>
 */
public class ServerQuery {
    private List<String> serverGroupIds;
    private List<ServerState> states;
    private String serverhostId;
    private String persistentServerId;
    private List<GroupServerType> serverGroupTypes;
    private List<String> serverGroupNames;
    private List<String> serverGroupTags;
    private List<Integer> numericalIds;
    private String sortBy;
    private String sortOrder;
    private Integer limit;
    private Integer offset;

    /**
     * Creates an empty query. Prefer {@link #create()}.
     */
    public ServerQuery() {}

    /**
     * Returns the group ID filter.
     *
     * @return the group ID filter, or null if not set
     */
    @Nullable public List<String> getServerGroupIds() {
        return serverGroupIds;
    }

    /**
     * Keeps only servers of these groups. Calling it again adds more IDs.
     *
     * @param serverGroupIds the group IDs
     * @return this query
     */
    public ServerQuery filterByServerGroupId(String... serverGroupIds) {
        if (this.serverGroupIds == null) {
            this.serverGroupIds = new ArrayList<>();
        }
        this.serverGroupIds.addAll(Arrays.asList(serverGroupIds));
        return this;
    }

    /**
     * Returns the state filter.
     *
     * @return the state filter, or null if not set
     */
    @Nullable public List<ServerState> getStates() {
        return states;
    }

    /**
     * Keeps only servers in one of these states. Calling it again adds more states.
     *
     * @param states the states, such as {@link ServerState#AVAILABLE}; {@link ServerState#UNKNOWN_STATE} is rejected
     * @return this query
     */
    public ServerQuery filterByState(ServerState... states) {
        if (this.states == null) {
            this.states = new ArrayList<>();
        }
        this.states.addAll(Arrays.asList(states));
        return this;
    }

    /**
     * Returns the serverhost filter.
     *
     * @return the serverhost filter, or null if not set
     */
    @Nullable public String getServerhostId() {
        return serverhostId;
    }

    /**
     * Keeps only servers running on this serverhost.
     *
     * @param serverhostId the serverhost ID
     * @return this query
     */
    public ServerQuery filterByServerhostId(String serverhostId) {
        this.serverhostId = serverhostId;
        return this;
    }

    /**
     * Returns the persistent server filter.
     *
     * @return the persistent server filter, or null if not set
     */
    @Nullable public String getPersistentServerId() {
        return persistentServerId;
    }

    /**
     * Keeps only servers of this persistent server.
     *
     * @param persistentServerId the persistent server ID
     * @return this query
     */
    public ServerQuery filterByPersistentServerId(String persistentServerId) {
        this.persistentServerId = persistentServerId;
        return this;
    }

    /**
     * Returns the type filter.
     *
     * @return the type filter, or null if not set
     */
    @Nullable public List<GroupServerType> getServerGroupTypes() {
        return serverGroupTypes;
    }

    /**
     * Keeps only servers whose group or persistent server has one of these types.
     *
     * @param types the types, such as {@link GroupServerType#PROXY}
     * @return this query
     */
    public ServerQuery filterByServerGroupType(GroupServerType... types) {
        if (this.serverGroupTypes == null) {
            this.serverGroupTypes = new ArrayList<>();
        }
        this.serverGroupTypes.addAll(Arrays.asList(types));
        return this;
    }

    /**
     * Returns the group name filter.
     *
     * @return the group name filter, or null if not set
     */
    @Nullable public List<String> getServerGroupNames() {
        return serverGroupNames;
    }

    /**
     * Keeps only servers of groups with one of these names. The controller compares names exactly, so case
     * matters. Servers of a persistent server with the same name are left out.
     *
     * @param names the group names
     * @return this query
     */
    public ServerQuery filterByServerGroupName(String... names) {
        if (this.serverGroupNames == null) {
            this.serverGroupNames = new ArrayList<>();
        }
        this.serverGroupNames.addAll(Arrays.asList(names));
        return this;
    }

    /**
     * Returns the tag filter.
     *
     * @return the tag filter, or null if not set
     */
    @Nullable public List<String> getTags() {
        return serverGroupTags;
    }

    /**
     * Keeps only servers whose group or persistent server has at least one of these tags. Calling it again adds
     * more tags.
     *
     * @param tags the tags
     * @return this query
     */
    public ServerQuery filterByTags(String... tags) {
        if (this.serverGroupTags == null) {
            this.serverGroupTags = new ArrayList<>();
        }
        this.serverGroupTags.addAll(Arrays.asList(tags));
        return this;
    }

    /**
     * Returns the numerical ID filter.
     *
     * @return the numerical ID filter, or null if not set
     */
    @Nullable public List<Integer> getNumericalIds() {
        return numericalIds;
    }

    /**
     * Keeps only servers with one of these numerical IDs, such as {@code 1} for {@code lobby-1}. Usually combined
     * with a group filter, because every group starts counting at 1.
     *
     * @param numericalIds the numerical IDs
     * @return this query
     */
    public ServerQuery filterByNumericalId(Integer... numericalIds) {
        if (this.numericalIds == null) {
            this.numericalIds = new ArrayList<>();
        }
        this.numericalIds.addAll(Arrays.asList(numericalIds));
        return this;
    }

    /**
     * Returns the raw sort field sent to the controller.
     *
     * @return the sort field value, or null if not set
     */
    @Nullable public String getSortBy() {
        return sortBy;
    }

    /**
     * Sets the field to sort by.
     *
     * @param sortBy the field to sort by, or null for the controller's order
     * @return this query
     */
    public ServerQuery sortBy(@Nullable SortField sortBy) {
        this.sortBy = sortBy != null ? sortBy.getValue() : null;
        return this;
    }

    /**
     * Sets the field to sort by.
     *
     * @param sortBy {@code created_at}, {@code updated_at}, {@code numerical_id} or {@code state}
     * @return this query
     * @deprecated use {@link #sortBy(SortField)}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public ServerQuery sortBy(String sortBy) {
        this.sortBy = sortBy;
        return this;
    }

    /**
     * Returns the raw sort order sent to the controller.
     *
     * @return the sort order value, or null if not set
     */
    @Nullable public String getSortOrder() {
        return sortOrder;
    }

    /**
     * Sets the sort order. The default is {@link SortOrder#ASC}.
     *
     * @param sortOrder the sort order, or null for the default
     * @return this query
     */
    public ServerQuery sortOrder(@Nullable SortOrder sortOrder) {
        this.sortOrder = sortOrder != null ? sortOrder.getValue() : null;
        return this;
    }

    /**
     * Sets the sort order.
     *
     * @param sortOrder {@code asc} or {@code desc}
     * @return this query
     * @deprecated use {@link #sortOrder(SortOrder)}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public ServerQuery sortOrder(String sortOrder) {
        this.sortOrder = sortOrder;
        return this;
    }

    /**
     * @deprecated use {@link #getTags()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    @Nullable public List<String> getServerGroupTags() {
        return getTags();
    }

    /**
     * @deprecated use {@link #filterByTags(String...)}, it also matches persistent servers; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public ServerQuery filterByServerGroupTags(String... tags) {
        return filterByTags(tags);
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
     * Sets the maximum number of servers to return. The controller rejects values outside 1 to 500.
     *
     * @param limit the maximum number of servers
     * @return this query
     */
    public ServerQuery limit(int limit) {
        this.limit = limit;
        return this;
    }

    /**
     * Returns the offset.
     *
     * @return the number of servers to skip, or null if not set
     */
    @Nullable public Integer getOffset() {
        return offset;
    }

    /**
     * Skips the first servers. Needs a {@link #limit} to page through the results.
     *
     * @param offset the number of servers to skip
     * @return this query
     */
    public ServerQuery offset(int offset) {
        this.offset = offset;
        return this;
    }

    /**
     * Creates an empty query that matches all servers.
     *
     * @return a new query
     */
    public static ServerQuery create() {
        return new ServerQuery();
    }

    /**
     * Fields servers can be sorted by.
     */
    public enum SortField {
        /**
         * The time the server was created.
         */
        CREATED_AT("created_at"),
        /**
         * The time the server was last changed.
         */
        UPDATED_AT("updated_at"),
        /**
         * The numerical ID, such as {@code 1} for {@code lobby-1}.
         */
        NUMERICAL_ID("numerical_id"),
        /**
         * The state name, sorted alphabetically.
         */
        STATE("state");

        private final String value;

        SortField(String value) {
            this.value = value;
        }

        /**
         * Returns the value the controller expects for this field.
         *
         * @return the controller value, such as {@code created_at}
         */
        public String getValue() {
            return value;
        }
    }

    /**
     * The direction servers are sorted in.
     */
    public enum SortOrder {
        /**
         * Smallest or oldest first.
         */
        ASC("asc"),
        /**
         * Largest or newest first.
         */
        DESC("desc");

        private final String value;

        SortOrder(String value) {
            this.value = value;
        }

        /**
         * Returns the value the controller expects for this order.
         *
         * @return {@code asc} or {@code desc}
         */
        public String getValue() {
            return value;
        }
    }
}
