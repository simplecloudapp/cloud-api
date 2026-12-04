package app.simplecloud.api.internal.networkcopy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RequiredRevisionsTest {

    // A revision the client was told while this many loads had begun.
    private record ToldRevision(long historyId, long revision, long loadsBegun) {
    }

    private record Copy(long historyId, long revision, long loadNumber) {
    }

    static Stream<Arguments> listCases() {
        return Stream.of(
                // Case, revisions told in this order, copy, held, unheld revision of another history.
                Arguments.of("nothing told", List.of(), copy(1, 5, 1), true, false),
                Arguments.of("same history, copy at the revision", List.of(told(1, 6, 1)), copy(1, 6, 1), true, false),
                Arguments.of("same history, copy above", List.of(told(1, 6, 1)), copy(1, 7, 1), true, false),
                Arguments.of("same history, copy below", List.of(told(1, 6, 1)), copy(1, 5, 1), false, false),
                Arguments.of("same history, copy below, loaded after", List.of(told(1, 6, 1)), copy(1, 5, 2), true, false),
                Arguments.of("lower revision told later does not lower", List.of(told(1, 7, 1), told(1, 6, 1)), copy(1, 6, 1), false, false),
                Arguments.of("higher revision told later raises", List.of(told(1, 6, 1), told(1, 7, 1)), copy(1, 6, 1), false, false),
                Arguments.of("higher revision told later counts its own loads", List.of(told(1, 6, 1), told(1, 7, 3)), copy(1, 5, 2), false, false),
                Arguments.of("equal revision told later keeps the first loads", List.of(told(1, 6, 1), told(1, 6, 3)), copy(1, 5, 2), true, false),
                Arguments.of("revision above the signed range", List.of(told(1, -1, 1)), copy(1, 5, 1), false, false),
                Arguments.of("copy above the signed range", List.of(told(1, 6, 1)), copy(1, -1, 1), true, false),
                Arguments.of("other history, loaded before", List.of(told(2, 4, 1)), copy(1, 9, 1), false, true),
                Arguments.of("other history, loaded after", List.of(told(2, 4, 1)), copy(1, 9, 2), true, false),
                Arguments.of("late revision of an ended history after a write of the new one",
                        List.of(told(2, 4, 1), told(1, 3, 1)), copy(1, 3, 1), false, true),
                Arguments.of("both histories, loaded after both", List.of(told(2, 4, 1), told(1, 3, 1)), copy(2, 4, 2), true, false),
                Arguments.of("both histories, copy holds only its own", List.of(told(1, 3, 1), told(2, 4, 1)), copy(2, 4, 1), false, true)
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("listCases")
    void copyHoldsEveryToldRevisionOfItsHistoryByRevisionAndEveryOtherOnlyByALoadAfterIt(
            String description,
            List<ToldRevision> toldRevisions,
            Copy copy,
            boolean held,
            boolean unheldOfAnotherHistory) {
        RequiredRevisions requiredRevisions = learnAll(toldRevisions);

        assertEquals(held, requiredRevisions.isHeldBy(copy.historyId(), copy.revision(), copy.loadNumber()));
        assertEquals(unheldOfAnotherHistory, requiredRevisions.hasUnheldRevisionOfAnotherHistory(copy.historyId(), copy.loadNumber()));
    }

    @Test
    void learningKeepsOneRevisionPerHistoryId() {
        RequiredRevisions requiredRevisions = learnAll(List.of(told(1, 6, 1), told(2, 4, 2), told(1, 7, 3), told(2, 3, 4)));

        List<RequiredRevision> expectedRevisions = List.of(
                new RequiredRevision(new StateRevision(1, 7), 3),
                new RequiredRevision(new StateRevision(2, 4), 2));
        assertEquals(expectedRevisions, requiredRevisions.revisions());
    }

    @Test
    void forgettingRemovesOnlyRevisionsLearnedBeforeTheLoadBegan() {
        RequiredRevisions requiredRevisions = learnAll(List.of(told(1, 6, 1), told(2, 4, 3)));

        assertEquals(List.of(new RequiredRevision(new StateRevision(2, 4), 3)), requiredRevisions.forgetLearnedBefore(3).revisions());
        assertEquals(List.of(), requiredRevisions.forgetLearnedBefore(4).revisions());
    }

    private static RequiredRevisions learnAll(List<ToldRevision> toldRevisions) {
        RequiredRevisions requiredRevisions = RequiredRevisions.NONE;
        for (ToldRevision toldRevision : toldRevisions) {
            StateRevision stateRevision = new StateRevision(toldRevision.historyId(), toldRevision.revision());
            requiredRevisions = requiredRevisions.withLearned(stateRevision, toldRevision.loadsBegun());
        }
        return requiredRevisions;
    }

    private static ToldRevision told(long historyId, long revision, long loadsBegun) {
        return new ToldRevision(historyId, revision, loadsBegun);
    }

    private static Copy copy(long historyId, long revision, long loadNumber) {
        return new Copy(historyId, revision, loadNumber);
    }
}
