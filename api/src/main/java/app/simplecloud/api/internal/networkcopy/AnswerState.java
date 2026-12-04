package app.simplecloud.api.internal.networkcopy;

import org.jetbrains.annotations.Nullable;

/**
 * Everything a read uses to decide whether the copy answers: the contents, the last handled pulse and the required
 * revisions, as one value, so a read never mixes two moments.
 *
 * <p>Only {@link #withLoadEnded} lets the required revisions forget what a load made obsolete, and it publishes the
 * loaded contents in the same step. Contents of an older load are refused after that. So the contents that answer
 * always hold what was forgotten. A record could not promise this: its constructor cannot be private.
 */
final class AnswerState {
    static final AnswerState NONE = new AnswerState(null, null, RequiredRevisions.NONE);

    private final @Nullable NetworkContents contents;
    private final @Nullable HandledPulse lastHandledPulse;
    private final RequiredRevisions requiredRevisions;

    private AnswerState(@Nullable NetworkContents contents,
                        @Nullable HandledPulse lastHandledPulse,
                        RequiredRevisions requiredRevisions) {
        this.contents = contents;
        this.lastHandledPulse = lastHandledPulse;
        this.requiredRevisions = requiredRevisions;
    }

    @Nullable NetworkContents contents() {
        return contents;
    }

    @Nullable HandledPulse lastHandledPulse() {
        return lastHandledPulse;
    }

    RequiredRevisions requiredRevisions() {
        return requiredRevisions;
    }

    /**
     * This state with other contents, as after a batch or a drop. The required revisions stay.
     */
    AnswerState withContents(@Nullable NetworkContents newContents) {
        refuseOlderLoad(newContents);
        return new AnswerState(newContents, lastHandledPulse, requiredRevisions);
    }

    /**
     * This state after a pulse that loaded nothing. The required revisions stay.
     */
    AnswerState withPulseHandled(NetworkContents newContents, HandledPulse handledPulse) {
        refuseOlderLoad(newContents);
        return new AnswerState(newContents, handledPulse, requiredRevisions);
    }

    /**
     * This state after a pulse whose load ended well: the loaded contents answer from now on, and the required
     * revisions forget what that load made obsolete.
     */
    AnswerState withLoadEnded(NetworkContents loadedContents, HandledPulse handledPulse) {
        refuseOlderLoad(loadedContents);
        RequiredRevisions remainingRevisions = requiredRevisions.withLoadEnded(loadedContents.loadNumber(), loadedContents.historyId());
        return new AnswerState(loadedContents, handledPulse, remainingRevisions);
    }

    AnswerState withLearned(StateRevision learnedRevision, long loadsBegun) {
        return new AnswerState(contents, lastHandledPulse, requiredRevisions.withLearned(learnedRevision, loadsBegun));
    }

    AnswerState withWriteWithoutRevision(long loadsBegun) {
        return new AnswerState(contents, lastHandledPulse, requiredRevisions.withWriteWithoutRevision(loadsBegun));
    }

    private void refuseOlderLoad(@Nullable NetworkContents newContents) {
        boolean olderLoad = newContents != null && contents != null && newContents.loadNumber() < contents.loadNumber();
        if (olderLoad) {
            throw new IllegalStateException("contents of load " + newContents.loadNumber()
                    + " cannot replace those of the later load " + contents.loadNumber());
        }
    }
}
