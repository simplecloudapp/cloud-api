package app.simplecloud.api.internal;

import app.simplecloud.api.CloudApiOptions;

import java.util.HashMap;
import java.util.Map;

/** Counts clients that share connections within this class loader. */
final class SharedResourceRegistry {

    private static final Map<SharingKey, SharedResources> OPEN = new HashMap<>();

    private SharedResourceRegistry() {
    }

    static SharedResources acquire(CloudApiOptions options) {
        SharingKey key = SharingKey.of(options);
        synchronized (OPEN) {
            SharedResources resources = OPEN.computeIfAbsent(key, SharedResources::new);
            resources.clientCount++;
            return resources;
        }
    }

    static void release(SharedResources resources) {
        synchronized (OPEN) {
            resources.clientCount--;
            if (resources.clientCount > 0) {
                return;
            }
            OPEN.remove(resources.key);
        }
        // A new client can open fresh connections while the old ones finish flushing.
        resources.close();
    }
}
