package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.web.ApiResponse;
import io.nats.client.Message;
import io.nats.client.impl.Headers;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class RevisionHeaders {
    private static final String HISTORY_HEADER = "X-SC-State-History";
    private static final String REVISION_HEADER = "X-SC-State-Revision";

    private RevisionHeaders() {
    }

    public static @Nullable StateRevision read(ApiResponse<?> response) {
        // The generated HTTP client stores header names in lower case.
        Map<String, List<String>> headers = response.getHeaders();
        List<String> historyIds = headers.get(HISTORY_HEADER.toLowerCase(Locale.ROOT));
        List<String> revisions = headers.get(REVISION_HEADER.toLowerCase(Locale.ROOT));
        return parse(historyIds, revisions);
    }

    public static @Nullable StateRevision read(Message message) {
        Headers headers = message.getHeaders();
        if (headers == null) {
            return null;
        }
        return parse(headers.get(HISTORY_HEADER), headers.get(REVISION_HEADER));
    }

    private static @Nullable StateRevision parse(
            @Nullable List<String> historyIdValues, @Nullable List<String> revisionValues
    ) {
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
