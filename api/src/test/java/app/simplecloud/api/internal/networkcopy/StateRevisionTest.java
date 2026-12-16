package app.simplecloud.api.internal.networkcopy;

import io.nats.client.impl.Headers;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class StateRevisionTest {

    @Test
    void httpHeadersInLowerCaseGiveTheRevision() {
        Map<String, List<String>> headers = Map.of(
                "x-sc-state-history", List.of("1"),
                "x-sc-state-revision", List.of("6")
        );

        assertEquals(new StateRevision(1, 6), StateRevision.fromHttpHeaders(headers));
    }

    @Test
    void httpHeadersWithoutTheRevisionGiveNone() {
        Map<String, List<String>> headers = Map.of("x-sc-state-history", List.of("1"));

        assertNull(StateRevision.fromHttpHeaders(headers));
    }

    @Test
    void httpHeaderThatIsNoNumberGivesNone() {
        Map<String, List<String>> headers = Map.of(
                "x-sc-state-history", List.of("1"),
                "x-sc-state-revision", List.of("six")
        );

        assertNull(StateRevision.fromHttpHeaders(headers));
    }

    @Test
    void natsHeadersGiveTheRevision() {
        Headers headers = new Headers()
                .put("X-SC-State-History", "18446744073709551615")
                .put("X-SC-State-Revision", "6");

        assertEquals(new StateRevision(-1, 6), StateRevision.fromNatsHeaders(headers));
    }

    @Test
    void natsMessageWithoutHeadersGivesNone() {
        assertNull(StateRevision.fromNatsHeaders(null));
    }

    @Test
    void natsHeadersWithoutTheHistoryIdGiveNone() {
        Headers headers = new Headers().put("X-SC-State-Revision", "6");

        assertNull(StateRevision.fromNatsHeaders(headers));
    }
}
