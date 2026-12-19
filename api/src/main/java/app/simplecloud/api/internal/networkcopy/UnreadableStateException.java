package app.simplecloud.api.internal.networkcopy;

import java.io.IOException;

/**
 * A state message or snapshot that breaks the Controller's protocol.
 */
final class UnreadableStateException extends IOException {

    UnreadableStateException(String message) {
        super(message);
    }

    UnreadableStateException(String message, Throwable cause) {
        super(message, cause);
    }
}
