package app.simplecloud.api.internal.networkcopy;

public interface NetworkCopyLifecycle {
    void finishInitialization();

    // A connection change must reach the copy even while a snapshot request is in flight.
    void recordConnectionChange();
}
