package app.simplecloud.api.internal.networkcopy;

import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AnswerStateTest {

    private static final HandledPulse PULSE = new HandledPulse(0, 0, true, StateCopyMode.STATE_COPY_MODE_ANSWER);

    @Test
    void endedLoadPublishesTheLoadedContentsAndForgetsWhatTheyHoldInOneStep() {
        NetworkContents firstLoadContents = buildContents(1, 5, 1);
        NetworkContents secondLoadContents = buildContents(1, 9, 2);
        RequiredRevision required = new RequiredRevision(new StateRevision(1, 9), 1);
        AnswerState learnedDuringFirstLoad = AnswerState.NONE
                .withPulseHandled(firstLoadContents, PULSE)
                .withRequiredRevision(required);

        AnswerState afterSecondLoad = learnedDuringFirstLoad.withPulseHandled(secondLoadContents, PULSE);

        assertSame(secondLoadContents, afterSecondLoad.findContentsMeetingRequirements());
        assertEquals(List.of(), afterSecondLoad.copyRequirements().revisions());
    }

    @Test
    void updatingMetricsKeepsTheRevisionRequiredByAWrite() {
        NetworkContents snapshot = buildContents(1, 5, 1);
        RequiredRevision required = new RequiredRevision(new StateRevision(1, 9), 1);
        AnswerState afterWrite = AnswerState.NONE
                .withPulseHandled(snapshot, PULSE)
                .withRequiredRevision(required);

        NetworkContents updatedMetrics = buildContents(1, 5, 1);
        AnswerState afterPulse = afterWrite.withPulseHandled(updatedMetrics, PULSE);

        assertNull(afterPulse.findContentsMeetingRequirements());
        NetworkContents afterBatch = buildContents(1, 9, 1);
        assertSame(afterBatch, afterPulse.withContents(afterBatch).findContentsMeetingRequirements());
    }

    @Test
    void contentsOfAnOlderLoadAreRefusedAfterALoadEnded() {
        NetworkContents firstLoadContents = buildContents(1, 5, 1);
        NetworkContents secondLoadContents = buildContents(1, 9, 2);
        AnswerState afterSecondLoad = AnswerState.NONE
                .withPulseHandled(firstLoadContents, PULSE)
                .withPulseHandled(secondLoadContents, PULSE);

        assertThrows(IllegalStateException.class, () -> afterSecondLoad.withContents(firstLoadContents));
        assertThrows(IllegalStateException.class, () -> afterSecondLoad.withPulseHandled(firstLoadContents, PULSE));
    }

    private static NetworkContents buildContents(long historyId, long revision, long loadNumber) {
        return new NetworkContents(historyId, revision, loadNumber, List.of(), List.of(), List.of());
    }
}
