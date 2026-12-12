package app.simplecloud.api.internal.networkcopy;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The revisions the copy must hold before it answers: those that write responses and events named and that no later
 * load made obsolete. One per history id, because within one history the higher revision holds the lower.
 *
 * <p>It also keeps the history ids that ended for this client: those it knew before a load that brought another
 * one. A snapshot comes from the primary's current history, so everything known earlier under another id is older
 * than the copy. A revision of an ended history is not required.
 *
 * <p>A write whose response named no revision is required too: only a copy whose load began after it holds it.
 *
 * @param lastLoadedHistoryId                  the history id of the copy of the last load that ended, null before
 *                                             the first
 * @param loadsBegunAtLastWriteWithoutRevision the loads begun when the last write without a revision was learned.
 *                                             Every copy has a load number of at least 1, so 0 requires nothing.
 */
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

    /**
     * These revisions after the client learned {@code learnedRevision} while {@code loadsBegun} loads had begun.
     * Within its history id the higher revision stays. An entry of another history id always stays: history ids have
     * no order, so neither entry makes the other obsolete. A revision of an ended history changes nothing.
     */
    CopyRequirements withLearned(StateRevision learnedRevision, long loadsBegun) {
        if (isHistoryEnded(learnedRevision.historyId())) {
            return this;
        }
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
        return new CopyRequirements(learnedRevisions, endedHistoryIds, lastLoadedHistoryId, loadsBegunAtLastWriteWithoutRevision);
    }

    /**
     * These revisions after the client learned of a write without a revision while {@code loadsBegun} loads had begun.
     */
    CopyRequirements withWriteWithoutRevision(long loadsBegun) {
        long laterLoadsBegun = Math.max(loadsBegun, loadsBegunAtLastWriteWithoutRevision);
        return new CopyRequirements(revisions, endedHistoryIds, lastLoadedHistoryId, laterLoadsBegun);
    }

    /**
     * These revisions after the load with this number ended well with a copy of {@code loadedHistoryId}. Every
     * history id known before the load began, other than the loaded one, ends: the one of the copy it replaces and
     * those of the revisions learned before it began. The copy holds those revisions and every revision of an ended
     * history, so they are dropped. A revision of another history learned during the load stays, and its history
     * does not end: it may be newer than the copy.
     */
    CopyRequirements withLoadEnded(long loadNumber, long loadedHistoryId) {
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
        // Back to a history this client saw end happens only with two primaries, which nothing promises for.
        nowEndedHistoryIds.remove(Long.valueOf(loadedHistoryId));
        List<RequiredRevision> remainingRevisions = new ArrayList<>(learnedDuringLoad.size());
        for (RequiredRevision requiredRevision : learnedDuringLoad) {
            boolean ofEndedHistory = nowEndedHistoryIds.contains(requiredRevision.stateRevision().historyId());
            if (!ofEndedHistory) {
                remainingRevisions.add(requiredRevision);
            }
        }
        while (nowEndedHistoryIds.size() > ENDED_HISTORY_ID_LIMIT) {
            nowEndedHistoryIds.removeFirst();
        }
        return new CopyRequirements(remainingRevisions, nowEndedHistoryIds, loadedHistoryId, loadsBegunAtLastWriteWithoutRevision);
    }

    boolean isHistoryEnded(long historyId) {
        return endedHistoryIds.contains(historyId);
    }

    /**
     * True when a copy at this history id and revision, loaded by the snapshot load with this number, holds every
     * revision.
     */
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
