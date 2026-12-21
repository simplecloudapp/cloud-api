package app.simplecloud.api.internal.group;

import app.simplecloud.api.group.GroupStartQueue;
import app.simplecloud.api.group.GroupStartQueueEntry;
import app.simplecloud.api.group.GroupStartQueueItem;
import app.simplecloud.api.group.GroupStartQueueItemStatus;
import app.simplecloud.api.web.models.ModelsListServerGroupStartQueueResponse;
import app.simplecloud.api.web.models.ModelsManualServerStartQueueItem;
import app.simplecloud.api.web.models.ModelsServerGroupStartQueueEntry;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Translates the controller's start queue into the SDK's. */
final class GroupStartQueueMapper {

    private GroupStartQueueMapper() {
    }

    static GroupStartQueue mapStartQueue(ModelsListServerGroupStartQueueResponse response) {
        List<GroupStartQueueEntry> entries = response.getItems() == null
                ? List.of()
                : response.getItems().stream().map(GroupStartQueueMapper::mapEntry).toList();

        return new GroupStartQueue(
                zeroIfNull(response.getCount()),
                zeroIfNull(response.getFailedStarts()),
                entries,
                zeroIfNull(response.getQueuedStarts()),
                zeroIfNull(response.getTotalStarts())
        );
    }

    private static GroupStartQueueEntry mapEntry(ModelsServerGroupStartQueueEntry entry) {
        List<GroupStartQueueItem> starts = entry.getStarts() == null
                ? List.of()
                : entry.getStarts().stream().map(GroupStartQueueMapper::mapItem).toList();

        return new GroupStartQueueEntry(
                zeroIfNull(entry.getFailedStarts()),
                zeroIfNull(entry.getQueuedStarts()),
                entry.getServerGroupId(),
                entry.getServerGroupName(),
                starts,
                zeroIfNull(entry.getTotalStarts())
        );
    }

    private static GroupStartQueueItem mapItem(ModelsManualServerStartQueueItem item) {
        String status = item.getStatus() == null ? null : item.getStatus().getValue();
        return new GroupStartQueueItem(
                item.getCreatedAt(),
                item.getFailureReason(),
                item.getId(),
                GroupStartQueueItemStatus.fromApiValue(status)
        );
    }

    private static int zeroIfNull(@Nullable Integer value) {
        return value != null ? value : 0;
    }
}
