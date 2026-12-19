package app.simplecloud.api.internal.networkcopy;

import java.util.List;

/**
 * The whole network at one revision, as {@code GET /v0/network-state} returns it.
 *
 * @param mode {@link CopyMode#SYNC} or {@link CopyMode#ANSWER}; the Controller sends no snapshot when copies are off
 */
record Snapshot(
        CopyMode mode,
        StateRevision revision,
        List<ServerItem> servers,
        List<GroupItem> groups,
        List<PersistentServerItem> persistentServers,
        List<ServerMetrics> metrics
) {
}
