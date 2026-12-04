package app.simplecloud.api.internal.networkcopy;

import org.jetbrains.annotations.Nullable;

/**
 * A revision the copy must hold before it answers, learned from a write response or an event.
 * {@code loadsBegunWhenLearned} is the number of snapshot loads begun when the client learned it.
 */
record RequiredRevision(StateRevision stateRevision, long loadsBegunWhenLearned) {

    /**
     * The revision to require once {@code learnedRevision} is learned while {@code storedRevision} is required.
     * Within one history id the higher revision stays. A revision of another history id replaces the stored one,
     * because history ids have no order.
     */
    static RequiredRevision chooseRevisionToRequire(@Nullable RequiredRevision storedRevision, RequiredRevision learnedRevision) {
        if (storedRevision == null) {
            return learnedRevision;
        }
        StateRevision storedStateRevision = storedRevision.stateRevision();
        StateRevision learnedStateRevision = learnedRevision.stateRevision();
        if (storedStateRevision.historyId() != learnedStateRevision.historyId()) {
            return learnedRevision;
        }
        boolean learnedIsHigher = Long.compareUnsigned(learnedStateRevision.revision(), storedStateRevision.revision()) > 0;
        return learnedIsHigher ? learnedRevision : storedRevision;
    }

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
