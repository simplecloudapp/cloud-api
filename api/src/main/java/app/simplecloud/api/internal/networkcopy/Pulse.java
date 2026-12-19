package app.simplecloud.api.internal.networkcopy;

import java.util.List;
import java.util.OptionalLong;

/**
 * The Controller's periodic statement of the network's newest relayed revision, its copy mode and the fresh server
 * metrics.
 *
 * @param checksum the XOR of the content hashes of all items at the revision, if the Controller has it
 */
record Pulse(StateRevision revision, CopyMode mode, List<ServerMetrics> metrics, OptionalLong checksum) {
}
