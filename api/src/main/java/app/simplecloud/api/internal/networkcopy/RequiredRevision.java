package app.simplecloud.api.internal.networkcopy;

/**
 * A revision the copy must hold before it answers, learned from a write response or an event.
 * {@code loadsBegunWhenLearned} is the number of snapshot loads begun when the client learned it.
 */
record RequiredRevision(StateRevision stateRevision, long loadsBegunWhenLearned) {

    /**
     * True when a copy at this history id and revision, loaded by the snapshot load with this number, holds this
     * revision. A load begun after the client learned the revision holds it whatever its history id, because a
     * snapshot is read at the head of the primary.
     */
    boolean isHeldBy(long copyHistoryId, long copyRevision, long copyLoadNumber) {
        boolean loadedAfterLearning = copyLoadNumber > loadsBegunWhenLearned;
        return loadedAfterLearning || stateRevision.isHeldBy(copyHistoryId, copyRevision);
    }

    boolean isHeldBy(NetworkContents contents) {
        return isHeldBy(contents.historyId(), contents.revision(), contents.loadNumber());
    }
}
