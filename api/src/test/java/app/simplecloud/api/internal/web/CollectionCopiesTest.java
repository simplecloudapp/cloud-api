package app.simplecloud.api.internal.web;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CollectionCopiesTest {

    @Test
    void mapCopy_keepsOrderAndNulls() {
        Map<String, Object> original = new LinkedHashMap<>();
        original.put("z", 1);
        original.put(null, "value");
        original.put("a", null);

        Map<String, Object> copy = CollectionCopies.copyMap(original);
        original.clear();

        assertEquals(Arrays.asList("z", null, "a"), new ArrayList<>(copy.keySet()));
        assertEquals(Arrays.asList(1, "value", null), new ArrayList<>(copy.values()));
    }

    @Test
    void copies_areReadOnlyAtEveryLevel() {
        List<Object> modes = new ArrayList<>(Arrays.asList("solo", null));
        Map<String, Object> limits = new LinkedHashMap<>(Map.of("modes", modes));
        List<Object> original = new ArrayList<>(List.of(limits));

        List<Object> copy = CollectionCopies.copyList(original);
        modes.clear();
        limits.clear();
        original.clear();

        Map<?, ?> copiedLimits = (Map<?, ?>) copy.getFirst();
        List<?> copiedModes = (List<?>) copiedLimits.get("modes");
        assertEquals(Arrays.asList("solo", null), copiedModes);
        assertThrows(UnsupportedOperationException.class, copy::clear);
        assertThrows(UnsupportedOperationException.class, copiedLimits::clear);
        assertThrows(UnsupportedOperationException.class, copiedModes::clear);
    }

    @Test
    void missingCollection_staysNullUnlessTheCallerWantsAnEmptyOne() {
        assertNull(CollectionCopies.copyMap(null));
        assertNull(CollectionCopies.copyList(null));
        assertEquals(Map.of(), CollectionCopies.copyMapOrEmpty(null));
    }
}
