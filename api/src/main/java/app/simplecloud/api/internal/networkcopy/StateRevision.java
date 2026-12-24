package app.simplecloud.api.internal.networkcopy;

/**
 * Names one change of the network. Revisions can only be compared within one history: the database starts a new
 * history whenever it may have lost changes. Revision numbers are unsigned.
 */
record StateRevision(long historyId, long number) {

    boolean hasSameHistoryAs(StateRevision other) {
        return historyId == other.historyId;
    }

    boolean isAfter(StateRevision other) {
        return hasSameHistoryAs(other) && Long.compareUnsigned(number, other.number) > 0;
    }

    boolean includes(StateRevision other) {
        return equals(other) || isAfter(other);
    }

    @Override
    public String toString() {
        return "revision " + Long.toUnsignedString(number) + " of history " + Long.toUnsignedString(historyId);
    }
}
