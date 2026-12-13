package app.simplecloud.api.internal.networkcopy;

record RequiredRevision(StateRevision stateRevision, long loadsBegunWhenLearned) {

    boolean isHeldBy(long copyHistoryId, long copyRevision, long copyLoadNumber) {
        boolean loadedAfterLearning = copyLoadNumber > loadsBegunWhenLearned;
        return loadedAfterLearning || stateRevision.isHeldBy(copyHistoryId, copyRevision);
    }

    boolean isHeldBy(NetworkContents contents) {
        return isHeldBy(contents.historyId(), contents.revision(), contents.loadNumber());
    }
}
