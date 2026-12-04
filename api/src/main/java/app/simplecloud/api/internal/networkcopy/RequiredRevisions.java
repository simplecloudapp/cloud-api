package app.simplecloud.api.internal.networkcopy;

import java.util.ArrayList;
import java.util.List;

/**
 * The revisions the copy must hold before it answers: those that write responses and events named and that no later
 * load made obsolete. One per history id, because within one history the higher revision holds the lower.
 */
record RequiredRevisions(List<RequiredRevision> revisions) {
    static final RequiredRevisions NONE = new RequiredRevisions(List.of());

    RequiredRevisions {
        revisions = List.copyOf(revisions);
    }

    /**
     * These revisions after the client learned {@code learnedRevision} while {@code loadsBegun} loads had begun.
     * Within its history id the higher revision stays. An entry of another history id always stays: history ids have
     * no order, so neither entry makes the other obsolete.
     */
    RequiredRevisions withLearned(StateRevision learnedRevision, long loadsBegun) {
        List<RequiredRevision> learnedRevisions = new ArrayList<>(revisions.size() + 1);
        boolean historyIdKnown = false;
        for (RequiredRevision requiredRevision : revisions) {
            StateRevision storedRevision = requiredRevision.stateRevision();
            if (storedRevision.historyId() != learnedRevision.historyId()) {
                learnedRevisions.add(requiredRevision);
                continue;
            }
            historyIdKnown = true;
            boolean learnedIsHigher = Long.compareUnsigned(learnedRevision.revision(), storedRevision.revision()) > 0;
            learnedRevisions.add(learnedIsHigher ? new RequiredRevision(learnedRevision, loadsBegun) : requiredRevision);
        }
        if (!historyIdKnown) {
            learnedRevisions.add(new RequiredRevision(learnedRevision, loadsBegun));
        }
        return new RequiredRevisions(learnedRevisions);
    }

    /**
     * True when a copy at this history id and revision, loaded by the snapshot load with this number, holds every
     * revision.
     */
    boolean isHeldBy(long copyHistoryId, long copyRevision, long copyLoadNumber) {
        for (RequiredRevision requiredRevision : revisions) {
            if (!requiredRevision.isHeldBy(copyHistoryId, copyRevision, copyLoadNumber)) {
                return false;
            }
        }
        return true;
    }

    /**
     * These revisions without those learned before the load with this number began. A copy from that load or a
     * later one holds them.
     */
    RequiredRevisions forgetLearnedBefore(long loadNumber) {
        List<RequiredRevision> remainingRevisions = new ArrayList<>(revisions.size());
        for (RequiredRevision requiredRevision : revisions) {
            boolean learnedBeforeLoad = requiredRevision.loadsBegunWhenLearned() < loadNumber;
            if (!learnedBeforeLoad) {
                remainingRevisions.add(requiredRevision);
            }
        }
        return new RequiredRevisions(remainingRevisions);
    }

    /**
     * True when a revision of another history id than the copy's is required that the copy does not hold. Only a
     * load begun after it was learned can hold it, so the copy must load.
     */
    boolean hasUnheldRevisionOfAnotherHistory(long copyHistoryId, long copyLoadNumber) {
        for (RequiredRevision requiredRevision : revisions) {
            boolean ofAnotherHistory = requiredRevision.stateRevision().historyId() != copyHistoryId;
            boolean loadedAfterLearning = copyLoadNumber > requiredRevision.loadsBegunWhenLearned();
            if (ofAnotherHistory && !loadedAfterLearning) {
                return true;
            }
        }
        return false;
    }
}
