package app.simplecloud.api.internal.networkstate;

import build.buf.gen.simplecloud.controller.v2.NetworkState;

import java.io.IOException;

/**
 * Loads the network's whole state from the controller.
 */
public interface SnapshotLoader {

    /**
     * @param reason why the client loads, one of {@link LoadReason}; the controller logs it
     */
    NetworkState loadSnapshot(LoadReason reason) throws IOException;
}
