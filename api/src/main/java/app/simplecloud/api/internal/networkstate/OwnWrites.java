package app.simplecloud.api.internal.networkstate;

import okhttp3.Interceptor;
import okhttp3.Response;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.Set;

/**
 * Remembers the network state revision that this client's own writes reached, so that a copy
 * answers reads only once it shows them.
 *
 * <p>The controller names the network's history id and revision in each successful write response.
 * That revision may also cover later writes by others, never fewer. A write response without one
 * is shown only by a copy whose load started after it.
 */
public final class OwnWrites implements Interceptor {

    private static final String HISTORY_ID_HEADER = "X-SC-State-History";
    private static final String REVISION_HEADER = "X-SC-State-Revision";
    private static final Set<String> WRITE_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");

    private long writeCount;
    private ReportedWrite lastReportedWrite;
    private long lastUnreportedWriteNumber;

    @Override
    public @NotNull Response intercept(@NotNull Chain chain) throws IOException {
        Response response = chain.proceed(chain.request());
        if (WRITE_METHODS.contains(chain.request().method()) && response.isSuccessful()) {
            recordWrite(response.header(HISTORY_ID_HEADER), response.header(REVISION_HEADER));
        }
        return response;
    }

    /**
     * Returns how many writes have finished so far. A snapshot whose load starts afterwards shows all of them.
     */
    synchronized long countWrites() {
        return writeCount;
    }

    synchronized void recordWrite(String historyIdHeader, String revisionHeader) {
        writeCount++;
        try {
            long historyId = Long.parseUnsignedLong(historyIdHeader);
            long revision = Long.parseUnsignedLong(revisionHeader);
            // Responses can arrive out of order; the higher revision of one history covers the lower.
            if (lastReportedWrite == null
                    || lastReportedWrite.historyId() != historyId
                    || Long.compareUnsigned(revision, lastReportedWrite.revision()) >= 0) {
                lastReportedWrite = new ReportedWrite(historyId, revision, writeCount);
            }
        } catch (NumberFormatException e) {
            // Also thrown for a missing header.
            lastUnreportedWriteNumber = writeCount;
        }
    }

    synchronized boolean areShownBy(StateCopy copy) {
        if (hasUnreportedWriteAfterLoadOf(copy)) {
            return false;
        }
        if (lastReportedWrite == null || lastReportedWrite.writeNumber() <= copy.writesBeforeLoad()) {
            return true;
        }
        return copy.historyId() == lastReportedWrite.historyId()
                && Long.compareUnsigned(copy.revision(), lastReportedWrite.revision()) >= 0;
    }

    synchronized boolean hasUnreportedWriteAfterLoadOf(StateCopy copy) {
        return lastUnreportedWriteNumber > copy.writesBeforeLoad();
    }

    private record ReportedWrite(long historyId, long revision, long writeNumber) {
    }
}
