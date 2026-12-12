package app.simplecloud.api.internal.networkcopy;

import io.nats.client.impl.Headers;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A point in the controller's history of one network: the revision counts its changes within the history id.
 * The controller names it in the headers of write responses and of server, group and persistent server events.
 * Revisions of two history ids say nothing about each other.
 */
public record StateRevision(long historyId, long revision) {
    private static final String HISTORY_HEADER = "X-SC-State-History";
    private static final String REVISION_HEADER = "X-SC-State-Revision";

    /**
     * The revision a write response names, or null when a header is missing or not a number.
     */
    public static @Nullable StateRevision fromHttpHeaders(Map<String, List<String>> headers) {
        // The generated HTTP client stores header names in lower case.
        List<String> historyIdValues = headers.get(HISTORY_HEADER.toLowerCase(Locale.ROOT));
        List<String> revisionValues = headers.get(REVISION_HEADER.toLowerCase(Locale.ROOT));
        return parse(historyIdValues, revisionValues);
    }

    /**
     * The revision an event was published at, or null when a header is missing or not a number.
     */
    public static @Nullable StateRevision fromNatsHeaders(@Nullable Headers headers) {
        if (headers == null) {
            return null;
        }
        List<String> historyIdValues = headers.get(HISTORY_HEADER);
        List<String> revisionValues = headers.get(REVISION_HEADER);
        return parse(historyIdValues, revisionValues);
    }

    /**
     * True when a copy at this history id and revision holds this revision: the history id is the same, and the
     * copy's revision is the same or higher, as unsigned numbers.
     */
    boolean isHeldBy(long copyHistoryId, long copyRevision) {
        if (copyHistoryId != historyId) {
            return false;
        }
        return Long.compareUnsigned(copyRevision, revision) >= 0;
    }

    private static @Nullable StateRevision parse(@Nullable List<String> historyIdValues, @Nullable List<String> revisionValues) {
        Long historyId = parseFirstNumber(historyIdValues);
        Long revision = parseFirstNumber(revisionValues);
        if (historyId == null || revision == null) {
            return null;
        }
        return new StateRevision(historyId, revision);
    }

    private static @Nullable Long parseFirstNumber(@Nullable List<String> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        try {
            return Long.parseUnsignedLong(values.getFirst());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
