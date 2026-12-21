package app.simplecloud.api.internal;

import app.simplecloud.api.CloudApiOptions;

import java.util.HashMap;
import java.util.Map;

/** Counts clients that share connections within this class loader. */
final class SharedResourceRegistry {

    private static final Map<SharedResourcesKey, SharedResources> OPEN_RESOURCES = new HashMap<>();

    private SharedResourceRegistry() {
    }

    static SharedResources acquire(CloudApiOptions options) {
        SharedResourcesKey key = SharedResourcesKey.of(options);
        synchronized (OPEN_RESOURCES) {
            SharedResources resources = OPEN_RESOURCES.computeIfAbsent(key, SharedResources::new);
            resources.clientCount++;
            return resources;
        }
    }

    static void release(SharedResources resources) {
        synchronized (OPEN_RESOURCES) {
            resources.clientCount--;
            if (resources.clientCount > 0) {
                return;
            }
            OPEN_RESOURCES.remove(resources.key);
        }
        // A new client can open fresh connections while the old ones finish flushing.
        resources.close();
    }
}
