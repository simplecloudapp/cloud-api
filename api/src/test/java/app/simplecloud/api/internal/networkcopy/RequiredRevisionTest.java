package app.simplecloud.api.internal.networkcopy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class RequiredRevisionTest {

    private enum Kept {
        STORED,
        LEARNED
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            # case                                   | stored history | stored revision | learned history | learned revision | kept
            nothing stored                           |                |                 | 1               | 6                | LEARNED
            same history, learned revision higher    | 1              | 6               | 1               | 7                | LEARNED
            same history, learned revision equal     | 1              | 6               | 1               | 6                | STORED
            same history, learned revision lower     | 1              | 6               | 1               | 5                | STORED
            same history, learned above signed range | 1              | 6               | 1               | -1               | LEARNED
            other history, learned revision lower    | 1              | 6               | 2               | 1                | LEARNED
            other history, learned revision higher   | 2              | 1               | 1               | 6                | LEARNED
            """)
    void learnedRevisionReplacesTheStoredOneOnlyWhenNewerInTheSameHistoryOrOfAnotherHistory(
            String description,
            Long storedHistoryId,
            Long storedRevision,
            long learnedHistoryId,
            long learnedRevision,
            Kept kept) {
        RequiredRevision storedRequiredRevision = storedHistoryId == null
                ? null
                : new RequiredRevision(new StateRevision(storedHistoryId, storedRevision), 0);
        RequiredRevision learnedRequiredRevision = new RequiredRevision(new StateRevision(learnedHistoryId, learnedRevision), 1);

        RequiredRevision chosenRevision = RequiredRevision.chooseRevisionToRequire(storedRequiredRevision, learnedRequiredRevision);

        assertSame(kept == Kept.STORED ? storedRequiredRevision : learnedRequiredRevision, chosenRevision);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            # case                                           | copy history | copy revision | copy load number | held
            same history, same revision                      | 1            | 6             | 2                | true
            same history, higher revision                    | 1            | 7             | 2                | true
            same history, lower revision                     | 1            | 5             | 2                | false
            same history, lower revision, loaded after       | 1            | 5             | 3                | true
            other history, higher revision                   | 2            | 9             | 2                | false
            other history, loaded after                      | 2            | 1             | 3                | true
            same history, revision above the signed range    | 1            | -1            | 2                | true
            """)
    void copyHoldsTheRequiredRevisionWhenItHasItOrWasLoadedAfterItWasLearned(
            String description,
            long copyHistoryId,
            long copyRevision,
            long copyLoadNumber,
            boolean held) {
        RequiredRevision requiredRevision = new RequiredRevision(new StateRevision(1, 6), 2);

        assertEquals(held, requiredRevision.isHeldBy(copyHistoryId, copyRevision, copyLoadNumber));
    }
}
