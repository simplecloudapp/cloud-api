package app.simplecloud.api.event;

/**
 * A subscription to events. Close it when you no longer need it.
 */
public interface Subscription extends AutoCloseable {

    /**
     * Unsubscribes from the event stream.
     *
     * <p>The handler gets no more events afterwards. Calling it again does nothing.
     */
    void unsubscribe();

    /**
     * Calls {@link #unsubscribe()}.
     */
    @Override
    default void close() {
        unsubscribe();
    }
}
