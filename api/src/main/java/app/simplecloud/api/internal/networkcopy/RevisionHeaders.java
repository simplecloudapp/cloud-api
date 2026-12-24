package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.web.ApiResponse;
import io.nats.client.Message;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** The headers in which the controller names the revision of a write or an event. */
final class RevisionHeaders {

    private static final String HISTORY = "X-SC-State-History";
    private static final String REVISION = "X-SC-State-Revision";

    private RevisionHeaders() {
    }

    /** Returns null when the controller could not name the revision. */
    static @Nullable StateRevision read(ApiResponse<?> response) {
        // The generated client keeps header names in lower case.
        List<String> historyIds = response.getHeaders().get(HISTORY.toLowerCase());
        List<String> revisions = response.getHeaders().get(REVISION.toLowerCase());
        if (historyIds == null || revisions == null) {
            return null;
        }
        return parse(historyIds.getFirst(), revisions.getFirst());
    }

    /** Returns null for events that belong to no revision, such as player events. */
    static @Nullable StateRevision read(Message message) {
        if (!message.hasHeaders()) {
            return null;
        }
        String historyId = message.getHeaders().getFirst(HISTORY);
        String revision = message.getHeaders().getFirst(REVISION);
        if (historyId == null || revision == null) {
            return null;
        }
        return parse(historyId, revision);
    }

    private static StateRevision parse(String historyId, String revision) {
        return new StateRevision(Long.parseUnsignedLong(historyId), Long.parseUnsignedLong(revision));
    }
}
