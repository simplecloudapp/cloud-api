package app.simplecloud.api.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class CacheConfigTest {

    private static final Duration WINDOW = Duration.ofMillis(250);

    @Test
    void eventBatchWindowSetsTheWindow() {
        CacheConfig config = CacheConfig.builder().eventBatchWindow(WINDOW).build();

        assertEquals(WINDOW, config.getEventBatchWindow());
    }

    // The deprecated names are what this test checks.
    @SuppressWarnings("removal")
    @Test
    void deprecatedEventDebounceTimeStillSetsAndReadsTheWindow() {
        CacheConfig config = CacheConfig.builder().eventDebounceTime(WINDOW).build();

        assertEquals(WINDOW, config.getEventBatchWindow());
        assertEquals(WINDOW, config.getEventDebounceTime());
    }
}
