package app.simplecloud.api.internal.networkstate;

import java.util.Optional;

/**
 * Gives the APIs the local copy of the network state while the controller lets it answer reads.
 */
public interface NetworkStateReads {

    /**
     * Reads always go over HTTP.
     */
    NetworkStateReads NONE = Optional::empty;

    /**
     * Returns a reader of the copy if it may answer reads now. When this is empty, read over HTTP.
     */
    Optional<StateCopyReader> findReader();
}
