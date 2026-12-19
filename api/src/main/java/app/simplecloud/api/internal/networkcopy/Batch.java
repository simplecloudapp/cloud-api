package app.simplecloud.api.internal.networkcopy;

import java.util.List;

/**
 * The changes after {@code baseRevisionNumber} up to {@code revision}: every item changed in between, as it is at
 * {@code revision}, and the ids of the deleted ones. A copy at a revision number from the base up to the batch's own
 * revision can apply it.
 */
record Batch(
        StateRevision revision,
        long baseRevisionNumber,
        List<ServerItem> servers,
        List<String> deletedServerIds,
        List<GroupItem> groups,
        List<String> deletedGroupIds,
        List<PersistentServerItem> persistentServers,
        List<String> deletedPersistentServerIds
) {
}
