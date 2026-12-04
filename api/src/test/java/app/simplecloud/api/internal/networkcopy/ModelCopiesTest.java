package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.web.JSON;
import app.simplecloud.api.web.models.ModelsServerSummary;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelCopiesTest {

    @Test
    void copySharesNoNestedMapOrList() {
        String summaryJson = "{\"server_id\":\"00000000-0000-4000-8000-000000000201\",\"state\":\"AVAILABLE\","
                + "\"cpu_usage\":0.5,\"properties\":{\"limits\":{\"slots\":[1,2]}},"
                + "\"server_group\":{\"name\":\"lobby\",\"tags\":[\"hub\"],\"properties\":{\"motd\":\"hello\"}},"
                + "\"unknown_field\":{\"kept\":true}}";
        ModelsServerSummary original = JSON.deserialize(summaryJson, ModelsServerSummary.class);

        ModelsServerSummary copy = ModelCopies.copyDeeply(original);
        boolean equalBeforeChanges = copy.equals(original);
        @SuppressWarnings("unchecked")
        Map<String, Object> copiedLimits = (Map<String, Object>) copy.getProperties().get("limits");
        @SuppressWarnings("unchecked")
        List<Object> copiedSlots = (List<Object>) copiedLimits.get("slots");
        copiedSlots.add(3.0);
        copy.getServerGroup().getTags().add("changed");
        copy.getServerGroup().getProperties().put("motd", "changed");

        assertTrue(equalBeforeChanges);
        assertEquals(JSON.deserialize(summaryJson, ModelsServerSummary.class), original);
    }

    @Test
    void copyKeepsNullWhereTheModelDefaultsToAnEmptyCollection() {
        String summaryJson = "{\"server_id\":\"00000000-0000-4000-8000-000000000201\",\"state\":\"AVAILABLE\","
                + "\"properties\":null,\"server_group\":{\"name\":\"lobby\",\"tags\":null}}";
        ModelsServerSummary original = JSON.deserialize(summaryJson, ModelsServerSummary.class);

        ModelsServerSummary copy = ModelCopies.copyDeeply(original);

        assertNull(copy.getProperties());
        assertNull(copy.getServerGroup().getTags());
    }
}
