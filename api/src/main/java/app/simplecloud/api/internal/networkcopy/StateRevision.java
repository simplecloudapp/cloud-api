package app.simplecloud.api.internal.networkcopy;

/** Revision numbers are unsigned and can only be compared within one history. */
public record StateRevision(long historyId, long number) {
    boolean isSameHistory(StateRevision other) {
        return historyId == other.historyId;
    }

    boolean isAfter(StateRevision other) {
        return isSameHistory(other) && Long.compareUnsigned(number, other.number) > 0;
    }

    boolean includes(StateRevision other) {
        return equals(other) || isAfter(other);
    }
}
