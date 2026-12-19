package app.simplecloud.api.internal.networkcopy;

import io.nats.client.Message;
import io.nats.client.impl.Headers;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * Reads the revision that a Controller write response or event names in its {@code X-SC-State-History} and
 * {@code X-SC-State-Revision} headers. Both are unsigned decimal numbers. A missing or malformed header names no
 * revision.
 */
public final class RevisionHeaders {

    private static final String HISTORY = "X-SC-State-History";
    private static final String REVISION = "X-SC-State-Revision";

    private RevisionHeaders() {
    }

    public static @Nullable StateRevision read(Map<String, List<String>> httpHeaders) {
        return parse(firstValue(httpHeaders, HISTORY), firstValue(httpHeaders, REVISION));
    }

    public static @Nullable StateRevision read(Message event) {
        Headers headers = event.getHeaders();
        if (headers == null) {
            return null;
        }
        return parse(headers.getFirst(HISTORY), headers.getFirst(REVISION));
    }

    private static @Nullable StateRevision parse(@Nullable String history, @Nullable String revision) {
        if (history == null || revision == null) {
            return null;
        }
        try {
            return new StateRevision(Long.parseUnsignedLong(history), Long.parseUnsignedLong(revision));
        } catch (NumberFormatException malformed) {
            return null;
        }
    }

    /**
     * HTTP header names ignore case; the generated client hands them over in lower case.
     */
    private static @Nullable String firstValue(Map<String, List<String>> httpHeaders, String name) {
        for (Map.Entry<String, List<String>> header : httpHeaders.entrySet()) {
            if (name.equalsIgnoreCase(header.getKey()) && !header.getValue().isEmpty()) {
                return header.getValue().getFirst();
            }
        }
        return null;
    }
}
