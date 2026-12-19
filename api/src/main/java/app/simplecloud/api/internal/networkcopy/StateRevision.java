package app.simplecloud.api.internal.networkcopy;

/**
 * A point in a network's change history. The history id names one unbroken run of the Controller's database. The
 * revision number counts the network's changes within that run. Both are unsigned 64-bit numbers.
 */
public record StateRevision(long historyId, long revisionNumber) {

    /**
     * Whether a copy at this revision holds every change up to {@code other}. Revision numbers of two histories say
     * nothing about each other.
     */
    public boolean includes(StateRevision other) {
        return isSameHistory(other) && Long.compareUnsigned(revisionNumber, other.revisionNumber) >= 0;
    }

    public boolean isSameHistory(StateRevision other) {
        return historyId == other.historyId;
    }

    @Override
    public String toString() {
        return Long.toUnsignedString(historyId) + "/" + Long.toUnsignedString(revisionNumber);
    }
}
