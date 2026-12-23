package app.simplecloud.api.internal.web;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class SubmittedCollectionsTest {

    @Test
    void mapCopy_keepsOrderNullsAndTheValuesThemselves() {
        Object nested = new ArrayList<>();
        Map<String, Object> original = new LinkedHashMap<>();
        original.put("z", nested);
        original.put(null, "value");
        original.put("a", null);

        Map<String, Object> copy = SubmittedCollections.copyMap(original);
        original.clear();

        assertEquals(Arrays.asList("z", null, "a"), new ArrayList<>(copy.keySet()));
        assertEquals(Arrays.asList(nested, "value", null), new ArrayList<>(copy.values()));
        assertSame(nested, copy.get("z"));
    }

    @Test
    void missingCollection_staysNull() {
        assertNull(SubmittedCollections.copyMap(null));
        assertNull(SubmittedCollections.copyList(null));
    }
}
