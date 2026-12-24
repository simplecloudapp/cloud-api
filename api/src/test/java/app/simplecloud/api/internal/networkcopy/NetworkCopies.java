package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.nats.FakeNatsClient;
import build.buf.gen.simplecloud.controller.v2.NetworkState;

/** Creates network copies for tests of other packages. */
public final class NetworkCopies {

    private NetworkCopies() {
    }

    /** Creates the copy of a network whose copies are off, so every read goes to the controller. */
    public static NetworkCopy createEmpty() {
        return new NetworkCopy(FakeNatsClient.withoutRequests());
    }

    public static NetworkContents createContents(NetworkState snapshot) {
        return new NetworkContents("network", NetworkRows.createFrom(snapshot));
    }
}
