package app.simplecloud.api.internal.networkcopy;

import java.io.IOException;

/**
 * The Controller does not let this client read the network state, for example because its credential is a token
 * limited to parts of the network.
 */
final class LoadRefusedException extends IOException {

    LoadRefusedException(String message) {
        super(message);
    }
}
