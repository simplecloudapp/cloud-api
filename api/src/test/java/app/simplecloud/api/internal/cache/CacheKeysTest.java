package app.simplecloud.api.internal.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

class CacheKeysTest {

    private static final String ID = "7A1B2C3D-4E5F-4A6B-8C7D-9E0F1A2B3C4D";

    @Test
    void idKeysIgnoreTheCaseOfTheId() {
        assertEquals(CacheKeys.server(ID.toLowerCase(Locale.ROOT)), CacheKeys.server(ID));
        assertEquals(CacheKeys.group(ID.toLowerCase(Locale.ROOT)), CacheKeys.group(ID));
        assertEquals(CacheKeys.persistentServer(ID.toLowerCase(Locale.ROOT)), CacheKeys.persistentServer(ID));
        assertEquals(CacheKeys.blueprint(ID.toLowerCase(Locale.ROOT)), CacheKeys.blueprint(ID));
    }

    @Test
    void listPatternCoversQueriesButNotSingleEntries() {
        assertTrue(CacheKeys.serverLists().matches(CacheKeys.serverQuery(List.of("lobby", 1))));
        assertTrue(CacheKeys.serverLists().matches(CacheKeys.serversOfGroup("lobby")));
        assertFalse(CacheKeys.serverLists().matches(CacheKeys.server(ID)));
    }
}
