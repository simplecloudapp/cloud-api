package app.simplecloud.api.internal.networkcopy;

import io.nats.client.impl.Headers;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A point in the controller's history of one network: the revision counts its changes within the epoch.
 * The controller names it in the headers of write responses and of server, group and persistent server events.
 * Ordered by epoch, then by revision, both as unsigned numbers.
 */
public record StateRevision(long epoch, long revision) implements Comparable<StateRevision> {
    private static final String EPOCH_HEADER = "X-SC-State-Epoch";
    private static final String REVISION_HEADER = "X-SC-State-Revision";

    @Override
    public int compareTo(StateRevision other) {
        int epochComparedToOther = Long.compareUnsigned(epoch, other.epoch);
        if (epochComparedToOther != 0) {
            return epochComparedToOther;
        }
        return Long.compareUnsigned(revision, other.revision);
    }

    /**
     * The revision a write response names, or null when a header is missing or not a number.
     */
    public static @Nullable StateRevision fromHttpHeaders(Map<String, List<String>> headers) {
        // The generated HTTP client stores header names in lower case.
        List<String> epochValues = headers.get(EPOCH_HEADER.toLowerCase(Locale.ROOT));
        List<String> revisionValues = headers.get(REVISION_HEADER.toLowerCase(Locale.ROOT));
        return parse(epochValues, revisionValues);
    }

    /**
     * The revision an event was published at, or null when a header is missing or not a number.
     */
    public static @Nullable StateRevision fromNatsHeaders(@Nullable Headers headers) {
        if (headers == null) {
            return null;
        }
        List<String> epochValues = headers.get(EPOCH_HEADER);
        List<String> revisionValues = headers.get(REVISION_HEADER);
        return parse(epochValues, revisionValues);
    }

    private static @Nullable StateRevision parse(@Nullable List<String> epochValues, @Nullable List<String> revisionValues) {
        Long epoch = parseFirstNumber(epochValues);
        Long revision = parseFirstNumber(revisionValues);
        if (epoch == null || revision == null) {
            return null;
        }
        return new StateRevision(epoch, revision);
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
