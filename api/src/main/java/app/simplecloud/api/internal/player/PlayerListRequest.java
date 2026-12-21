package app.simplecloud.api.internal.player;

import app.simplecloud.api.player.PlayerQuery;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The filters of one player list, captured when the caller asks for it, because a {@link PlayerQuery} stays
 * mutable. Times and online times keep the query's types: one the controller can't take must fail the
 * returned future, not the capture.
 */
record PlayerListRequest(
        @Nullable Boolean online,
        @Nullable String serverName,
        @Nullable String proxyName,
        @Nullable List<String> playerIds,
        @Nullable Instant firstSeenFrom,
        @Nullable Instant firstSeenTo,
        @Nullable Instant lastSeenFrom,
        @Nullable Instant lastSeenTo,
        @Nullable Long onlineTimeSecondsMin,
        @Nullable Long onlineTimeSecondsMax,
        @Nullable String search,
        @Nullable String sortBy,
        @Nullable String sortOrder,
        @Nullable Integer limit,
        @Nullable Integer offset
) {

    static PlayerListRequest capture(@Nullable PlayerQuery query) {
        if (query == null) {
            return capture(PlayerQuery.create());
        }

        List<UUID> playerIds = query.getPlayerIds();
        PlayerQuery.SortField sortBy = query.getSortBy();
        PlayerQuery.SortOrder sortOrder = query.getSortOrder();
        return new PlayerListRequest(
                query.getOnline(),
                query.getServerName(),
                query.getProxyName(),
                playerIds != null ? playerIds.stream().map(UUID::toString).toList() : null,
                query.getFirstSeenFrom(),
                query.getFirstSeenTo(),
                query.getLastSeenFrom(),
                query.getLastSeenTo(),
                query.getOnlineTimeSecondsMin(),
                query.getOnlineTimeSecondsMax(),
                query.getSearch(),
                sortBy != null ? sortBy.getValue() : null,
                sortOrder != null ? sortOrder.getValue() : null,
                query.getLimit(),
                query.getOffset()
        );
    }
}
