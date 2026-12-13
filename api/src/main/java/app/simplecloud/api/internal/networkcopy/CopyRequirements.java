package app.simplecloud.api.internal.networkcopy;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

// Revisions can only be compared within one history. A snapshot from the primary supersedes
// every requirement known before its request began, even after a history change.
record CopyRequirements(List<RequiredRevision> revisions,
                         @Nullable Long currentHistoryId,
                         @Nullable Long previousHistoryId,
                         long loadsBegunAtLastWriteWithoutRevision) {
    static final CopyRequirements NONE = new CopyRequirements(List.of(), null, null, 0);

    CopyRequirements {
        revisions = List.copyOf(revisions);
    }

    CopyRequirements withRequiredRevision(RequiredRevision incoming) {
        StateRevision learnedRevision = incoming.stateRevision();
        if (isPreviousHistory(learnedRevision.historyId())) {
            return this;
        }
        List<RequiredRevision> updated = new ArrayList<>(revisions);
        for (int i = 0; i < revisions.size(); i++) {
            StateRevision stored = revisions.get(i).stateRevision();
            if (stored.historyId() != learnedRevision.historyId()) {
                continue;
            }
            if (Long.compareUnsigned(learnedRevision.revision(), stored.revision()) <= 0) {
                return this;
            }
            updated.set(i, incoming);
            return new CopyRequirements(updated, currentHistoryId, previousHistoryId, loadsBegunAtLastWriteWithoutRevision);
        }
        updated.add(incoming);
        return new CopyRequirements(updated, currentHistoryId, previousHistoryId, loadsBegunAtLastWriteWithoutRevision);
    }

    CopyRequirements withWriteWithoutRevision(long loadsBegun) {
        long laterLoadsBegun = Math.max(loadsBegun, loadsBegunAtLastWriteWithoutRevision);
        return new CopyRequirements(revisions, currentHistoryId, previousHistoryId, laterLoadsBegun);
    }

    CopyRequirements afterSnapshotLoad(long loadNumber, long loadedHistoryId) {
        Long previous = previousHistoryId;
        if (currentHistoryId != null && currentHistoryId != loadedHistoryId) {
            previous = currentHistoryId;
        }
        List<RequiredRevision> pending = new ArrayList<>();
        for (RequiredRevision required : revisions) {
            if (required.loadsBegunWhenLearned() < loadNumber) {
                continue;
            }
            if (previous != null && previous == required.stateRevision().historyId()) {
                continue;
            }
            pending.add(required);
        }
        return new CopyRequirements(pending, loadedHistoryId, previous, loadsBegunAtLastWriteWithoutRevision);
    }

    boolean isPreviousHistory(long historyId) {
        return previousHistoryId != null && previousHistoryId == historyId;
    }

    boolean isHeldBy(long copyHistoryId, long copyRevision, long copyLoadNumber) {
        if (hasUnheldWriteWithoutRevision(copyLoadNumber)) {
            return false;
        }
        for (RequiredRevision requiredRevision : revisions) {
            if (!requiredRevision.isHeldBy(copyHistoryId, copyRevision, copyLoadNumber)) {
                return false;
            }
        }
        return true;
    }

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

    boolean hasUnheldWriteWithoutRevision(long copyLoadNumber) {
        return copyLoadNumber <= loadsBegunAtLastWriteWithoutRevision;
    }
}
