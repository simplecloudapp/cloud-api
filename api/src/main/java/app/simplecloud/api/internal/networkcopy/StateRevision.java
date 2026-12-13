package app.simplecloud.api.internal.networkcopy;

import io.nats.client.impl.Headers;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Map;

public record StateRevision(long historyId, long revision) {
    private static final String HISTORY_HEADER = "X-SC-State-History";
    private static final String REVISION_HEADER = "X-SC-State-Revision";

    public static @Nullable StateRevision fromHttpHeaders(Map<String, List<String>> headers) {
        // The generated HTTP client stores header names in lower case.
        List<String> historyIdValues = headers.get(HISTORY_HEADER.toLowerCase(Locale.ROOT));
        List<String> revisionValues = headers.get(REVISION_HEADER.toLowerCase(Locale.ROOT));
        return parse(historyIdValues, revisionValues);
    }

    public static @Nullable StateRevision fromNatsHeaders(@Nullable Headers headers) {
        if (headers == null) {
            return null;
        }
        List<String> historyIdValues = headers.get(HISTORY_HEADER);
        List<String> revisionValues = headers.get(REVISION_HEADER);
        return parse(historyIdValues, revisionValues);
    }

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
