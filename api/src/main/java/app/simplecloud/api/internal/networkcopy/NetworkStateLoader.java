package app.simplecloud.api.internal.networkcopy;

import java.io.IOException;
import java.util.Optional;

/**
 * Loads a snapshot of the network from the Controller.
 */
interface NetworkStateLoader {

    /**
     * @param reason why the client loads, for the Controller's logs
     * @return the snapshot, or an empty Optional if the Controller keeps copies of this network off
     * @throws LoadRefusedException     if the Controller does not let this client read the network state
     * @throws UnreadableStateException if the snapshot breaks the protocol
     * @throws IOException              if the request failed
     */
    Optional<Snapshot> load(LoadReason reason) throws IOException;
}
