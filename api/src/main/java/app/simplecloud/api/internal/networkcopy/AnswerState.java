package app.simplecloud.api.internal.networkcopy;

import org.jetbrains.annotations.Nullable;

// Publish contents and requirements together so a reader cannot pair an old copy with cleared requirements.
final class AnswerState {
    static final AnswerState NONE = new AnswerState(null, null, CopyRequirements.NONE);

    private final @Nullable NetworkContents contents;
    private final @Nullable HandledPulse lastHandledPulse;
    private final CopyRequirements copyRequirements;

    private AnswerState(@Nullable NetworkContents contents,
                        @Nullable HandledPulse lastHandledPulse,
                        CopyRequirements copyRequirements) {
        this.contents = contents;
        this.lastHandledPulse = lastHandledPulse;
        this.copyRequirements = copyRequirements;
    }

    @Nullable NetworkContents findContentsMeetingRequirements() {
        if (contents == null || !copyRequirements.isHeldBy(contents.historyId(), contents.revision(), contents.loadNumber())) {
            return null;
        }
        return contents;
    }

    @Nullable HandledPulse lastHandledPulse() {
        return lastHandledPulse;
    }

    CopyRequirements copyRequirements() {
        return copyRequirements;
    }

    AnswerState withContents(@Nullable NetworkContents newContents) {
        refuseOlderLoad(newContents);
        return new AnswerState(newContents, lastHandledPulse, copyRequirements);
    }

    AnswerState withPulseHandled(NetworkContents newContents, HandledPulse handledPulse) {
        refuseOlderLoad(newContents);
        boolean newSnapshot = contents == null || contents.loadNumber() != newContents.loadNumber();
        CopyRequirements remaining = newSnapshot
                ? copyRequirements.afterSnapshotLoad(newContents.loadNumber(), newContents.historyId())
                : copyRequirements;
        return new AnswerState(newContents, handledPulse, remaining);
    }

    AnswerState withRequiredRevision(RequiredRevision required) {
        return new AnswerState(contents, lastHandledPulse, copyRequirements.withRequiredRevision(required));
    }

    AnswerState withWriteWithoutRevision(long loadsBegun) {
        return new AnswerState(contents, lastHandledPulse, copyRequirements.withWriteWithoutRevision(loadsBegun));
    }

    private void refuseOlderLoad(@Nullable NetworkContents newContents) {
        boolean olderLoad = newContents != null && contents != null && newContents.loadNumber() < contents.loadNumber();
        if (olderLoad) {
            throw new IllegalStateException("contents of load " + newContents.loadNumber()
                    + " cannot replace those of the later load " + contents.loadNumber());
        }
    }
}
