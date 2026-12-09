package app.simplecloud.api.player;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * Filters, sorting and paging for {@link PlayerApi#list(PlayerQuery)}. All filters are combined with AND.
 *
 * <p>Without a sort the controller sorts by last seen, newest first. Without a limit it returns 50 players.
 *
 * <pre>{@code
 * PlayerQuery query = PlayerQuery.create()
 *         .filterByOnline(true)
 *         .sortBy(PlayerQuery.SortField.ONLINE_TIME)
 *         .limit(10);
 * }</pre>
 */
public class PlayerQuery {

    /**
     * The highest limit the controller accepts.
     */
    public static final int MAX_LIMIT = 1000;

    private @Nullable Boolean online;
    private @Nullable String serverName;
    private @Nullable String proxyName;
    private @Nullable List<UUID> playerIds;
    private @Nullable Instant firstSeenFrom;
    private @Nullable Instant firstSeenTo;
    private @Nullable Instant lastSeenFrom;
    private @Nullable Instant lastSeenTo;
    private @Nullable Long onlineTimeSecondsMin;
    private @Nullable Long onlineTimeSecondsMax;
    private @Nullable String search;
    private @Nullable SortField sortBy;
    private @Nullable SortOrder sortOrder;
    private @Nullable Integer limit;
    private @Nullable Integer offset;

    /**
     * Creates an empty query. Prefer {@link #create()}.
     */
    public PlayerQuery() {}

    /**
     * Creates an empty query that matches all players.
     *
     * @return a new query
     */
    public static PlayerQuery create() {
        return new PlayerQuery();
    }

    /**
     * Keeps only online or only offline players.
     *
     * @param online true for online players, false for offline players
     * @return this query
     */
    public PlayerQuery filterByOnline(boolean online) {
        this.online = online;
        return this;
    }

    /**
     * Keeps only players on the server with this exact cloud name, such as {@code lobby-1}. Implies
     * {@code filterByOnline(true)}.
     *
     * @param serverName the cloud name of the server
     * @return this query
     */
    public PlayerQuery filterByServer(String serverName) {
        this.serverName = serverName;
        return this;
    }

    /**
     * Keeps only players on the proxy with this exact name, such as {@code proxy-1}. Implies
     * {@code filterByOnline(true)}.
     *
     * @param proxyName the cloud name of the proxy
     * @return this query
     */
    public PlayerQuery filterByProxy(String proxyName) {
        this.proxyName = proxyName;
        return this;
    }

    /**
     * Keeps only players with one of these UUIDs. Calling it again adds more UUIDs.
     *
     * @param playerIds the UUIDs to keep
     * @return this query
     */
    public PlayerQuery filterByPlayerId(UUID... playerIds) {
        if (this.playerIds == null) {
            this.playerIds = new ArrayList<>();
        }
        this.playerIds.addAll(Arrays.asList(playerIds));
        return this;
    }

    /**
     * Keeps only players first seen in this time range. Both bounds are inclusive.
     *
     * @param from the earliest time, or null for no lower bound
     * @param to the latest time, or null for no upper bound
     * @return this query
     */
    public PlayerQuery filterByFirstSeen(@Nullable Instant from, @Nullable Instant to) {
        this.firstSeenFrom = from;
        this.firstSeenTo = to;
        return this;
    }

    /**
     * Keeps only players last seen in this time range. Both bounds are inclusive.
     *
     * @param from the earliest time, or null for no lower bound
     * @param to the latest time, or null for no upper bound
     * @return this query
     */
    public PlayerQuery filterByLastSeen(@Nullable Instant from, @Nullable Instant to) {
        this.lastSeenFrom = from;
        this.lastSeenTo = to;
        return this;
    }

    /**
     * Keeps only players whose accumulated online time is in this range. Both bounds are inclusive.
     *
     * @param min the lowest online time in seconds, or null for no lower bound
     * @param max the highest online time in seconds, or null for no upper bound
     * @return this query
     * @throws IllegalArgumentException if a bound is negative
     */
    public PlayerQuery filterByOnlineTimeSeconds(@Nullable Long min, @Nullable Long max) {
        if ((min != null && min < 0) || (max != null && max < 0)) {
            throw new IllegalArgumentException("online time bounds must be >= 0");
        }
        this.onlineTimeSecondsMin = min;
        this.onlineTimeSecondsMax = max;
        return this;
    }

    /**
     * Keeps only players whose current name contains this text, ignoring case.
     *
     * @param search the text to look for
     * @return this query
     */
    public PlayerQuery search(String search) {
        this.search = search;
        return this;
    }

    /**
     * Sets the sort field. The default is {@link SortField#LAST_SEEN}.
     *
     * @param sortBy the field to sort by
     * @return this query
     */
    public PlayerQuery sortBy(SortField sortBy) {
        this.sortBy = sortBy;
        return this;
    }

    /**
     * Sets the sort order. The default is {@link app.simplecloud.api.SortOrder#DESC}.
     *
     * @param sortOrder the sort order
     * @return this query
     */
    public PlayerQuery sortOrder(app.simplecloud.api.SortOrder sortOrder) {
        this.sortOrder = SortOrder.valueOf(sortOrder.name());
        return this;
    }

    /**
     * @deprecated use {@link #sortOrder(app.simplecloud.api.SortOrder)}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public PlayerQuery sortOrder(SortOrder sortOrder) {
        this.sortOrder = sortOrder;
        return this;
    }

    /**
     * Sets the maximum number of players to return. The default is 50.
     *
     * @param limit the page size, between 1 and {@link #MAX_LIMIT}
     * @return this query
     * @throws IllegalArgumentException if the limit is out of range
     */
    public PlayerQuery limit(int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new IllegalArgumentException("limit must be between 1 and " + MAX_LIMIT);
        }
        this.limit = limit;
        return this;
    }

    /**
     * Sets how many players to skip, for paging.
     *
     * @param offset the number of players to skip
     * @return this query
     * @throws IllegalArgumentException if the offset is negative
     */
    public PlayerQuery offset(int offset) {
        if (offset < 0) {
            throw new IllegalArgumentException("offset must be >= 0");
        }
        this.offset = offset;
        return this;
    }

    /**
     * Returns the online filter, or null if not set.
     *
     * @return the online filter, or null if not set
     */
    public @Nullable Boolean getOnline() {
        return online;
    }

    /**
     * Returns the server name filter, or null if not set.
     *
     * @return the server name filter, or null if not set
     */
    public @Nullable String getServerName() {
        return serverName;
    }

    /**
     * Returns the proxy name filter, or null if not set.
     *
     * @return the proxy name filter, or null if not set
     */
    public @Nullable String getProxyName() {
        return proxyName;
    }

    /**
     * Returns the player UUID filter, or null if not set.
     *
     * @return the player UUID filter, or null if not set
     */
    public @Nullable List<UUID> getPlayerIds() {
        return playerIds;
    }

    /**
     * Returns the lower first seen bound, or null if not set.
     *
     * @return the lower first seen bound, or null if not set
     */
    public @Nullable Instant getFirstSeenFrom() {
        return firstSeenFrom;
    }

    /**
     * Returns the upper first seen bound, or null if not set.
     *
     * @return the upper first seen bound, or null if not set
     */
    public @Nullable Instant getFirstSeenTo() {
        return firstSeenTo;
    }

    /**
     * Returns the lower last seen bound, or null if not set.
     *
     * @return the lower last seen bound, or null if not set
     */
    public @Nullable Instant getLastSeenFrom() {
        return lastSeenFrom;
    }

    /**
     * Returns the upper last seen bound, or null if not set.
     *
     * @return the upper last seen bound, or null if not set
     */
    public @Nullable Instant getLastSeenTo() {
        return lastSeenTo;
    }

    /**
     * Returns the lower online time bound in seconds, or null if not set.
     *
     * @return the lower online time bound in seconds, or null if not set
     */
    public @Nullable Long getOnlineTimeSecondsMin() {
        return onlineTimeSecondsMin;
    }

    /**
     * Returns the upper online time bound in seconds, or null if not set.
     *
     * @return the upper online time bound in seconds, or null if not set
     */
    public @Nullable Long getOnlineTimeSecondsMax() {
        return onlineTimeSecondsMax;
    }

    /**
     * Returns the name search text, or null if not set.
     *
     * @return the name search text, or null if not set
     */
    public @Nullable String getSearch() {
        return search;
    }

    /**
     * Returns the sort field, or null for the default.
     *
     * @return the sort field, or null for the default
     */
    public @Nullable SortField getSortBy() {
        return sortBy;
    }

    /**
     * Returns the sort order, or null for the default. In 1.0.0 this returns {@link app.simplecloud.api.SortOrder}.
     *
     * @return the sort order, or null for the default
     */
    public @Nullable SortOrder getSortOrder() {
        return sortOrder;
    }

    /**
     * Returns the limit, or null for the default.
     *
     * @return the limit, or null for the default
     */
    public @Nullable Integer getLimit() {
        return limit;
    }

    /**
     * Returns the offset, or null for none.
     *
     * @return the offset, or null for none
     */
    public @Nullable Integer getOffset() {
        return offset;
    }

    /**
     * Fields players can be sorted by.
     */
    public enum SortField {
        /**
         * The current name, ignoring case.
         */
        NAME("name"),
        /**
         * The time the player first joined the network.
         */
        FIRST_SEEN("first_seen"),
        /**
         * The time the player was last online.
         */
        LAST_SEEN("last_seen"),
        /**
         * The accumulated online time.
         */
        ONLINE_TIME("online_time_seconds");

        private final String value;

        SortField(String value) {
            this.value = value;
        }

        /**
         * Returns the value the controller expects for this field.
         *
         * @return the controller value, such as {@code last_seen}
         */
        public String getValue() {
            return value;
        }
    }

    /**
     * The direction players are sorted in.
     *
     * @deprecated use {@link app.simplecloud.api.SortOrder}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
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
