package app.simplecloud.api.internal.web;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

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
    void copies_areIndependentAndEditableAtEveryLevel() {
        List<Object> modes = new ArrayList<>(Arrays.asList("solo", null));
        Map<String, Object> limits = new LinkedHashMap<>(Map.of("modes", modes));
        List<Object> original = new ArrayList<>(List.of(limits));

        List<Object> copy = CollectionCopies.copyList(original);
        Map<?, ?> copiedLimits = (Map<?, ?>) copy.getFirst();
        List<?> copiedModes = (List<?>) copiedLimits.get("modes");
        copiedModes.clear();
        copiedLimits.clear();
        copy.clear();

        assertEquals(List.of(Map.of("modes", Arrays.asList("solo", null))), original);
    }

    @Test
    void missingCollection_staysNullUnlessTheCallerWantsAnEmptyOne() {
        assertNull(CollectionCopies.copyMap(null));
        assertNull(CollectionCopies.copyList(null));

        Map<String, Object> empty = CollectionCopies.copyMapOrEmpty(null);
        empty.put("key", "value");
        assertEquals(Map.of("key", "value"), empty);
    }
}
