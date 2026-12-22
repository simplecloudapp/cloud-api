package app.simplecloud.api.internal;

import app.simplecloud.api.CloudApiOptions;

import java.util.HashMap;
import java.util.Map;

/** Counts clients that share connections within this class loader. */
final class SharedConnectionsRegistry {

    private static final Map<SharedConnectionsKey, SharedConnections> OPEN_CONNECTIONS = new HashMap<>();

    private SharedConnectionsRegistry() {
    }

    static SharedConnections acquire(CloudApiOptions options) {
        SharedConnectionsKey key = SharedConnectionsKey.of(options);
        synchronized (OPEN_CONNECTIONS) {
            SharedConnections sharedConnections = OPEN_CONNECTIONS.computeIfAbsent(key, SharedConnections::new);
            sharedConnections.clientCount++;
            return sharedConnections;
        }
    }

    static void release(SharedConnections sharedConnections) {
        synchronized (OPEN_CONNECTIONS) {
            sharedConnections.clientCount--;
            if (sharedConnections.clientCount > 0) {
                return;
            }
            OPEN_CONNECTIONS.remove(sharedConnections.key);
        }
        // A new client can open fresh connections while the old ones finish flushing.
        sharedConnections.close();
    }
}
