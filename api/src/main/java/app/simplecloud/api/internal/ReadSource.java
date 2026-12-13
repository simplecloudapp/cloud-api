package app.simplecloud.api.internal;

import app.simplecloud.api.cache.EntityType;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.internal.networkcopy.NetworkContents;
import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;
import org.jetbrains.annotations.Nullable;

public final class ReadSource {
    private final NetworkCopySynchronizer synchronizer;
    private final QueryCache cache;
    private final EntityType entityType;
    private volatile boolean copyAnsweredSinceCacheCleared;

    public ReadSource(NetworkCopySynchronizer synchronizer, QueryCache cache, EntityType entityType) {
        this.synchronizer = synchronizer;
        this.cache = cache;
        this.entityType = entityType;
    }

    public @Nullable NetworkContents selectCopyOrPrepareHttp() {
        NetworkContents contents = synchronizer.findReadableContents();
        if (contents != null) {
            copyAnsweredSinceCacheCleared = true;
            return contents;
        }

        // Local reads skip cache refreshes. Clear the flag last so concurrent HTTP reads also clear stale entries.
        if (copyAnsweredSinceCacheCleared) {
            cache.invalidateByType(entityType);
            copyAnsweredSinceCacheCleared = false;
        }
        return null;
    }
}
