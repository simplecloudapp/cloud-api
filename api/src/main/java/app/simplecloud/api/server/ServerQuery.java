package app.simplecloud.api.server;

import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.web.CollectionCopies;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Query parameters for filtering and sorting server lists.
 *
 * <p>Use the builder methods to construct queries. Example:
 * <pre>
 * ServerQuery query = ServerQuery.create()
 *     .filterByServerGroupId("0a7d1b2c-3e4f-4a5b-8c6d-7e8f9a0b1c2d")
 *     .filterByState(ServerState.AVAILABLE, ServerState.STARTING)
 *     .filterByNumericalId(1, 5, 10)
 *     .sortBy("created_at")
 *     .sortOrder("desc");
 * </pre>
 *
 * <p>A read with a query that breaks a rule of a builder method fails with a
 * {@link app.simplecloud.api.CloudApiException} ({@link app.simplecloud.api.CloudApiException.Reason#INVALID_REQUEST}).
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

    public ServerQuery() {
    }

    /** Returns an editable copy of the group ID filter, or {@code null} if unset. Edits do not change the query. */
    @Nullable
    public List<String> getServerGroupIds() {
        return CollectionCopies.copyList(serverGroupIds);
    }

    /**
     * Filter by one or more server group IDs. Each ID is a UUID in its usual 36-character form, such as
     * {@code 0a7d1b2c-3e4f-4a5b-8c6d-7e8f9a0b1c2d}, in lower or upper case.
     *
     * @param serverGroupIds the server group IDs to filter by
     * @return this query for chaining
     */
    public ServerQuery filterByServerGroupId(String... serverGroupIds) {
        if (this.serverGroupIds == null) {
            this.serverGroupIds = new ArrayList<>();
        }
        this.serverGroupIds.addAll(Arrays.asList(serverGroupIds));
        return this;
    }

    /** Returns an editable copy of the state filter, or {@code null} if unset. Edits do not change the query. */
    @Nullable
    public List<ServerState> getStates() {
        return CollectionCopies.copyList(states);
    }

    /**
     * Filter by one or more server states.
     *
     * <p>{@link ServerState#UNKNOWN_STATE} is not allowed.
     *
     * @param states the states to filter by (e.g., AVAILABLE, STARTING)
     * @return this query for chaining
     */
    public ServerQuery filterByState(ServerState... states) {
        if (this.states == null) {
            this.states = new ArrayList<>();
        }
        this.states.addAll(Arrays.asList(states));
        return this;
    }

    @Nullable
    public String getServerhostId() {
        return serverhostId;
    }

    /**
     * Filter by serverhost ID. The ID is a UUID in its usual 36-character form, in lower or upper case.
     *
     * @param serverhostId the serverhost ID to filter by
     * @return this query for chaining
     */
    public ServerQuery filterByServerhostId(String serverhostId) {
        this.serverhostId = serverhostId;
        return this;
    }

    @Nullable
    public String getPersistentServerId() {
        return persistentServerId;
    }

    /**
     * Filter by persistent server ID. The ID is a UUID in its usual 36-character form, in lower or upper case.
     *
     * @param persistentServerId the persistent server ID to filter by
     * @return this query for chaining
     */
    public ServerQuery filterByPersistentServerId(String persistentServerId) {
        this.persistentServerId = persistentServerId;
        return this;
    }

    /** Returns an editable copy of the group type filter, or {@code null} if unset. Edits do not change the query. */
    @Nullable
    public List<GroupServerType> getServerGroupTypes() {
        return CollectionCopies.copyList(serverGroupTypes);
    }

    /**
     * Filter by one or more server group types.
     *
     * <p>{@link GroupServerType#UNKNOWN_SERVER} is not allowed.
     *
     * @param types the server group types to filter by (e.g., SERVER, PROXY)
     * @return this query for chaining
     */
    public ServerQuery filterByServerGroupType(GroupServerType... types) {
        if (this.serverGroupTypes == null) {
            this.serverGroupTypes = new ArrayList<>();
        }
        this.serverGroupTypes.addAll(Arrays.asList(types));
        return this;
    }

    /** Returns an editable copy of the group name filter, or {@code null} if unset. Edits do not change the query. */
    @Nullable
    public List<String> getServerGroupNames() {
        return CollectionCopies.copyList(serverGroupNames);
    }

    /**
     * Filter by one or more server group names. A server matches the name of its group or of the persistent server it
     * was started from, exactly.
     * No name may be blank, contain a comma or have spaces around it.
     *
     * <p>Pass each name separately, for example {@code filterByServerGroupName("lobby", "bedwars")}.
     * A single {@code "lobby,bedwars"} filter fails with {@code INVALID_REQUEST} even when using HTTP.
     *
     * @param names the server group names to filter by
     * @return this query for chaining
     */
    public ServerQuery filterByServerGroupName(String... names) {
        if (this.serverGroupNames == null) {
            this.serverGroupNames = new ArrayList<>();
        }
        this.serverGroupNames.addAll(Arrays.asList(names));
        return this;
    }

    /** Returns an editable copy of the tag filter, or {@code null} if unset. Edits do not change the query. */
    @Nullable
    public List<String> getServerGroupTags() {
        return CollectionCopies.copyList(serverGroupTags);
    }

    /**
     * Filter by one or more server group tags (matches if any tag matches).
     * No tag may be blank, contain a comma or have spaces around it.
     *
     * @param tags the tags to filter by
     * @return this query for chaining
     */
    public ServerQuery filterByServerGroupTags(String... tags) {
        if (this.serverGroupTags == null) {
            this.serverGroupTags = new ArrayList<>();
        }
        this.serverGroupTags.addAll(Arrays.asList(tags));
        return this;
    }

    /** Returns an editable copy of the numerical ID filter, or {@code null} if unset. Edits do not change the query. */
    @Nullable
    public List<Integer> getNumericalIds() {
        return CollectionCopies.copyList(numericalIds);
    }

    /**
     * Filter by one or more numerical IDs.
     *
     * @param numericalIds the numerical IDs to filter by (e.g., 1, 5, 10)
     * @return this query for chaining
     */
    public ServerQuery filterByNumericalId(Integer... numericalIds) {
        if (this.numericalIds == null) {
            this.numericalIds = new ArrayList<>();
        }
        this.numericalIds.addAll(Arrays.asList(numericalIds));
        return this;
    }

    @Nullable
    public String getSortBy() {
        return sortBy;
    }

    /**
     * Set the field to sort by: {@code created_at}, {@code updated_at}, {@code numerical_id} or {@code state}.
     * Servers that are equal in this field keep their order without a sort field. Null removes the sort field.
     *
     * @param sortBy the field name
     * @return this query for chaining
     */
    public ServerQuery sortBy(String sortBy) {
        this.sortBy = sortBy;
        return this;
    }

    @Nullable
    public String getSortOrder() {
        return sortOrder;
    }

    /**
     * Set the sort order: {@code asc} or {@code desc}. Without a sort order, servers are sorted ascending. Null
     * removes the sort order.
     *
     * @param sortOrder "asc" for ascending or "desc" for descending
     * @return this query for chaining
     */
    public ServerQuery sortOrder(String sortOrder) {
        this.sortOrder = sortOrder;
        return this;
    }

    /**
     * Creates a new empty server query.
     *
     * @return a new ServerQuery instance
     */
    public static ServerQuery create() {
        return new ServerQuery();
    }
}
