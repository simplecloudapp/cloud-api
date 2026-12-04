package app.simplecloud.api.internal.networkcopy;

import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AnswerStateTest {

    private static final HandledPulse PULSE = new HandledPulse(0, 0, true, StateCopyMode.STATE_COPY_MODE_ANSWER);

    @Test
    void endedLoadPublishesTheLoadedContentsAndForgetsWhatTheyHoldInOneStep() {
        NetworkContents firstLoadContents = buildContents(1, 5, 1);
        NetworkContents secondLoadContents = buildContents(1, 9, 2);
        AnswerState learnedDuringFirstLoad = AnswerState.NONE
                .withPulseHandled(firstLoadContents, PULSE)
                .withLearned(new StateRevision(1, 9), 1);

        AnswerState afterSecondLoad = learnedDuringFirstLoad.withLoadEnded(secondLoadContents, PULSE);

        assertSame(secondLoadContents, afterSecondLoad.contents());
        assertEquals(List.of(), afterSecondLoad.requiredRevisions().revisions());
    }

    @Test
    void contentsOfAnOlderLoadAreRefusedAfterALoadEnded() {
        NetworkContents firstLoadContents = buildContents(1, 5, 1);
        NetworkContents secondLoadContents = buildContents(1, 9, 2);
        AnswerState afterSecondLoad = AnswerState.NONE
                .withPulseHandled(firstLoadContents, PULSE)
                .withLoadEnded(secondLoadContents, PULSE);

        assertThrows(IllegalStateException.class, () -> afterSecondLoad.withContents(firstLoadContents));
        assertThrows(IllegalStateException.class, () -> afterSecondLoad.withPulseHandled(firstLoadContents, PULSE));
        assertThrows(IllegalStateException.class, () -> afterSecondLoad.withLoadEnded(firstLoadContents, PULSE));
    }

    private static NetworkContents buildContents(long historyId, long revision, long loadNumber) {
        return new NetworkContents(historyId, revision, loadNumber, List.of(), List.of(), List.of());
    }
}
