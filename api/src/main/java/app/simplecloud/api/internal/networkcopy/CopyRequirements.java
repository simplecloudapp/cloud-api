package app.simplecloud.api.internal.networkcopy;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

// Revisions can only be compared within one history. A snapshot from the primary supersedes
// every requirement known before its request began, even after a history change.
record CopyRequirements(List<RequiredRevision> revisions,
                         List<Long> endedHistoryIds,
                         @Nullable Long lastLoadedHistoryId,
                         long loadsBegunAtLastWriteWithoutRevision) {
    static final CopyRequirements NONE = new CopyRequirements(List.of(), List.of(), null, 0);
    // Enough for the switchovers whose late events can still arrive; an older id that is dropped costs one load.
    static final int ENDED_HISTORY_ID_LIMIT = 8;

    CopyRequirements {
        revisions = List.copyOf(revisions);
        endedHistoryIds = List.copyOf(endedHistoryIds);
    }

    CopyRequirements withRequiredRevision(RequiredRevision incoming) {
        StateRevision learnedRevision = incoming.stateRevision();
        if (isHistoryEnded(learnedRevision.historyId())) {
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
            return new CopyRequirements(updated, endedHistoryIds, lastLoadedHistoryId, loadsBegunAtLastWriteWithoutRevision);
        }
        updated.add(incoming);
        return new CopyRequirements(updated, endedHistoryIds, lastLoadedHistoryId, loadsBegunAtLastWriteWithoutRevision);
    }

    CopyRequirements withWriteWithoutRevision(long loadsBegun) {
        long laterLoadsBegun = Math.max(loadsBegun, loadsBegunAtLastWriteWithoutRevision);
        return new CopyRequirements(revisions, endedHistoryIds, lastLoadedHistoryId, laterLoadsBegun);
    }

    CopyRequirements afterSnapshotLoad(long loadNumber, long loadedHistoryId) {
        List<Long> nowEndedHistoryIds = new ArrayList<>(endedHistoryIds);
        if (lastLoadedHistoryId != null) {
            endHistory(nowEndedHistoryIds, lastLoadedHistoryId, loadedHistoryId);
        }
        List<RequiredRevision> learnedDuringLoad = new ArrayList<>(revisions.size());
        for (RequiredRevision requiredRevision : revisions) {
            boolean learnedBeforeLoad = requiredRevision.loadsBegunWhenLearned() < loadNumber;
            if (learnedBeforeLoad) {
                endHistory(nowEndedHistoryIds, requiredRevision.stateRevision().historyId(), loadedHistoryId);
            } else {
                learnedDuringLoad.add(requiredRevision);
            }
        }
        nowEndedHistoryIds.remove(Long.valueOf(loadedHistoryId));
        // A late event from the previous history can arrive during the load.
        learnedDuringLoad.removeIf(required -> nowEndedHistoryIds.contains(required.stateRevision().historyId()));
        while (nowEndedHistoryIds.size() > ENDED_HISTORY_ID_LIMIT) {
            nowEndedHistoryIds.removeFirst();
        }
        return new CopyRequirements(learnedDuringLoad, nowEndedHistoryIds, loadedHistoryId, loadsBegunAtLastWriteWithoutRevision);
    }

    boolean isHistoryEnded(long historyId) {
        return endedHistoryIds.contains(historyId);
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

    private static void endHistory(List<Long> endedHistoryIds, long historyId, long loadedHistoryId) {
        boolean alreadyEnded = endedHistoryIds.contains(historyId);
        if (historyId != loadedHistoryId && !alreadyEnded) {
            endedHistoryIds.add(historyId);
        }
    }
}
