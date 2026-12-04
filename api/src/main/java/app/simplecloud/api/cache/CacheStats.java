package app.simplecloud.api.cache;

import org.jetbrains.annotations.ApiStatus;

/**
 * How often the cache could answer a read.
 *
 * @param hitCount reads answered with fresh data
 * @param missCount reads that had to fetch from the controller
 * @param staleHitCount reads answered with stale data that was then fetched again
 * @param evictionCount entries dropped because the cache was full or they expired
 * @param entryCount the current number of entries, as an estimate
 * @param hitRate the share of reads answered from the cache, stale ones included, from 0 to 1
 */
public record CacheStats(
        long hitCount, long missCount, long staleHitCount, long evictionCount, long entryCount, double hitRate) {

    /**
     * @deprecated use {@link #hitCount()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public long getHitCount() {
        return hitCount;
    }

    /**
     * @deprecated use {@link #missCount()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public long getMissCount() {
        return missCount;
    }

    /**
     * @deprecated use {@link #staleHitCount()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public long getStaleHitCount() {
        return staleHitCount;
    }

    /**
     * @deprecated use {@link #evictionCount()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public long getEvictionCount() {
        return evictionCount;
    }

    /**
     * @deprecated use {@link #entryCount()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public long getEntryCount() {
        return entryCount;
    }

    /**
     * @deprecated use {@link #hitRate()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public double getHitRate() {
        return hitRate;
    }

    @Override
    public String toString() {
        return String.format(
                "CacheStats[hits=%d, misses=%d, staleHits=%d, evictions=%d, entries=%d, hitRate=%.2f%%]",
                hitCount, missCount, staleHitCount, evictionCount, entryCount, hitRate * 100);
    }
}
