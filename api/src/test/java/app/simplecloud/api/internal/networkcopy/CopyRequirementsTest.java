package app.simplecloud.api.internal.networkcopy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CopyRequirementsTest {

    private sealed interface Step permits LearnedRevision, EndedLoad, WriteWithoutRevision {
    }

    // A revision the client learned while this many loads had begun.
    private record LearnedRevision(long historyId, long revision, long loadsBegun) implements Step {
    }

    private record EndedLoad(long loadNumber, long loadedHistoryId) implements Step {
    }

    // A write whose response named no revision, learned while this many loads had begun.
    private record WriteWithoutRevision(long loadsBegun) implements Step {
    }

    private record Copy(long historyId, long revision, long loadNumber) {
    }

    static Stream<Arguments> listCases() {
        return Stream.of(
                // Case, steps in this order, copy, held, unheld revision of another history, unheld write without a revision,
                // ended history ids.
                Arguments.of("nothing learned", List.of(), copy(1, 5, 1), true, false, false, List.of()),
                Arguments.of("same history, copy at the revision", List.of(learned(1, 6, 1)), copy(1, 6, 1), true, false, false, List.of()),
                Arguments.of("same history, copy above", List.of(learned(1, 6, 1)), copy(1, 7, 1), true, false, false, List.of()),
                Arguments.of("same history, copy below", List.of(learned(1, 6, 1)), copy(1, 5, 1), false, false, false, List.of()),
                Arguments.of("same history, copy below, loaded after", List.of(learned(1, 6, 1)), copy(1, 5, 2), true, false, false, List.of()),
                Arguments.of("lower revision learned later does not lower",
                        List.of(learned(1, 7, 1), learned(1, 6, 1)), copy(1, 6, 1), false, false, false, List.of()),
                Arguments.of("higher revision learned later raises",
                        List.of(learned(1, 6, 1), learned(1, 7, 1)), copy(1, 6, 1), false, false, false, List.of()),
                Arguments.of("higher revision learned later counts its own loads",
                        List.of(learned(1, 6, 1), learned(1, 7, 3)), copy(1, 5, 2), false, false, false, List.of()),
                Arguments.of("equal revision learned later keeps the first loads",
                        List.of(learned(1, 6, 1), learned(1, 6, 3)), copy(1, 5, 2), true, false, false, List.of()),
                Arguments.of("revision above the signed range", List.of(learned(1, -1, 1)), copy(1, 5, 1), false, false, false, List.of()),
                Arguments.of("lower revision learned later does not lower one above the signed range",
                        List.of(learned(1, -1, 1), learned(1, 6, 1)), copy(1, 6, 1), false, false, false, List.of()),
                Arguments.of("copy above the signed range", List.of(learned(1, 6, 1)), copy(1, -1, 1), true, false, false, List.of()),
                Arguments.of("other history, loaded before", List.of(learned(2, 4, 1)), copy(1, 9, 1), false, true, false, List.of()),
                Arguments.of("other history, loaded after", List.of(learned(2, 4, 1)), copy(1, 9, 2), true, false, false, List.of()),
                Arguments.of("late revision of an unseen history after a write of the new one",
                        List.of(learned(2, 4, 1), learned(1, 3, 1)), copy(1, 3, 1), false, true, false, List.of()),
                Arguments.of("both histories, loaded after both",
                        List.of(learned(2, 4, 1), learned(1, 3, 1)), copy(2, 4, 2), true, false, false, List.of()),
                Arguments.of("both histories, copy holds only its own",
                        List.of(learned(1, 3, 1), learned(2, 4, 1)), copy(2, 4, 1), false, true, false, List.of()),
                Arguments.of("late revision after a switchover costs no load and no wait",
                        List.of(endedLoad(1, 1), endedLoad(2, 2), learned(1, 9, 2)), copy(2, 5, 2), true, false, false, List.of(1L)),
                Arguments.of("load ends the history of a revision learned before it began",
                        List.of(endedLoad(1, 1), learned(3, 4, 1), endedLoad(2, 2)), copy(2, 5, 2), true, false, false, List.of(1L, 3L)),
                Arguments.of("revision learned during the load stays and its history does not end",
                        List.of(endedLoad(1, 1), learned(3, 4, 2), endedLoad(2, 2)), copy(2, 5, 2), false, true, false, List.of(1L)),
                Arguments.of("revision of the replaced history learned during the load is dropped",
                        List.of(endedLoad(1, 1), learned(1, 9, 2), endedLoad(2, 2)), copy(2, 5, 2), true, false, false, List.of(1L)),
                Arguments.of("revision of the loaded history learned before the load is dropped",
                        List.of(endedLoad(1, 1), learned(2, 9, 1), endedLoad(2, 2)), copy(2, 5, 2), true, false, false, List.of(1L)),
                Arguments.of("eight ended ids are all kept",
                        List.of(endedLoad(1, 1), endedLoad(2, 2), endedLoad(3, 3), endedLoad(4, 4), endedLoad(5, 5),
                                endedLoad(6, 6), endedLoad(7, 7), endedLoad(8, 8), endedLoad(9, 9), learned(1, 3, 9)),
                        copy(9, 5, 9), true, false, false, List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L)),
                Arguments.of("the ninth ended id drops the oldest",
                        List.of(endedLoad(1, 1), endedLoad(2, 2), endedLoad(3, 3), endedLoad(4, 4), endedLoad(5, 5),
                                endedLoad(6, 6), endedLoad(7, 7), endedLoad(8, 8), endedLoad(9, 9), endedLoad(10, 10),
                                learned(1, 3, 10)),
                        copy(10, 5, 10), false, true, false, List.of(2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L)),
                Arguments.of("write without a revision, copy loaded before it",
                        List.of(writeWithoutRevision(1)), copy(1, 9, 1), false, false, true, List.of()),
                Arguments.of("write without a revision, copy loaded after it",
                        List.of(writeWithoutRevision(1)), copy(1, 5, 2), true, false, false, List.of()),
                Arguments.of("an earlier write without a revision does not lower a later one",
                        List.of(writeWithoutRevision(3), writeWithoutRevision(1)), copy(1, 5, 3), false, false, true, List.of()),
                Arguments.of("an ended load keeps a write without a revision learned during it",
                        List.of(writeWithoutRevision(2), endedLoad(2, 1)), copy(1, 5, 2), false, false, true, List.of()),
                Arguments.of("a history loaded again is no longer ended",
                        List.of(endedLoad(1, 1), endedLoad(2, 2), endedLoad(3, 1), learned(1, 9, 3)),
                        copy(1, 5, 3), false, false, false, List.of(2L))
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("listCases")
    void copyHoldsEveryLearnedRevisionOfItsHistoryByRevisionAndEveryOtherOnlyByALoadAfterIt(
            String description,
            List<Step> steps,
            Copy copy,
            boolean held,
            boolean unheldOfAnotherHistory,
            boolean unheldWriteWithoutRevision,
            List<Long> endedHistoryIds) {
        CopyRequirements copyRequirements = applyAll(steps);

        assertEquals(held, copyRequirements.isHeldBy(copy.historyId(), copy.revision(), copy.loadNumber()), "held");
        assertEquals(unheldOfAnotherHistory, copyRequirements.hasUnheldRevisionOfAnotherHistory(copy.historyId(), copy.loadNumber()),
                "unheld revision of another history");
        assertEquals(unheldWriteWithoutRevision, copyRequirements.hasUnheldWriteWithoutRevision(copy.loadNumber()),
                "unheld write without a revision");
        assertEquals(endedHistoryIds, copyRequirements.endedHistoryIds(), "ended history ids");
    }

    @Test
    void learningKeepsOneRevisionPerHistoryId() {
        CopyRequirements copyRequirements = applyAll(List.of(learned(1, 6, 1), learned(2, 4, 2), learned(1, 7, 3), learned(2, 3, 4)));

        List<RequiredRevision> expectedRevisions = List.of(
                new RequiredRevision(new StateRevision(1, 7), 3),
                new RequiredRevision(new StateRevision(2, 4), 2));
        assertEquals(expectedRevisions, copyRequirements.revisions());
    }

    @Test
    void endedLoadRemovesOnlyRevisionsLearnedBeforeItBegan() {
        CopyRequirements copyRequirements = applyAll(List.of(learned(1, 6, 1), learned(1, 7, 3), learned(2, 4, 3)));

        assertEquals(List.of(new RequiredRevision(new StateRevision(1, 7), 3), new RequiredRevision(new StateRevision(2, 4), 3)),
                copyRequirements.afterSnapshotLoad(3, 1).revisions());
        assertEquals(List.of(), copyRequirements.afterSnapshotLoad(4, 1).revisions());
    }

    private static CopyRequirements applyAll(List<Step> steps) {
        CopyRequirements copyRequirements = CopyRequirements.NONE;
        for (Step step : steps) {
            copyRequirements = switch (step) {
                case LearnedRevision learned -> {
                    StateRevision revision = new StateRevision(learned.historyId(), learned.revision());
                    yield copyRequirements.withRequiredRevision(new RequiredRevision(revision, learned.loadsBegun()));
                }
                case EndedLoad endedLoad -> copyRequirements.afterSnapshotLoad(endedLoad.loadNumber(), endedLoad.loadedHistoryId());
                case WriteWithoutRevision write -> copyRequirements.withWriteWithoutRevision(write.loadsBegun());
            };
        }
        return copyRequirements;
    }

    private static LearnedRevision learned(long historyId, long revision, long loadsBegun) {
        return new LearnedRevision(historyId, revision, loadsBegun);
    }

    private static EndedLoad endedLoad(long loadNumber, long loadedHistoryId) {
        return new EndedLoad(loadNumber, loadedHistoryId);
    }

    private static WriteWithoutRevision writeWithoutRevision(long loadsBegun) {
        return new WriteWithoutRevision(loadsBegun);
    }

    private static Copy copy(long historyId, long revision, long loadNumber) {
        return new Copy(historyId, revision, loadNumber);
    }
}
