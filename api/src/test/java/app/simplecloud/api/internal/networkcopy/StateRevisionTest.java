package app.simplecloud.api.internal.networkcopy;

import io.nats.client.impl.Headers;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StateRevisionTest {

    @Test
    void httpHeadersInLowerCaseGiveTheRevision() {
        Map<String, List<String>> headers = Map.of(
                "x-sc-state-epoch", List.of("1"),
                "x-sc-state-revision", List.of("6")
        );

        assertEquals(new StateRevision(1, 6), StateRevision.fromHttpHeaders(headers));
    }

    @Test
    void httpHeadersWithoutTheRevisionGiveNone() {
        Map<String, List<String>> headers = Map.of("x-sc-state-epoch", List.of("1"));

        assertNull(StateRevision.fromHttpHeaders(headers));
    }

    @Test
    void httpHeaderThatIsNoNumberGivesNone() {
        Map<String, List<String>> headers = Map.of(
                "x-sc-state-epoch", List.of("1"),
                "x-sc-state-revision", List.of("six")
        );

        assertNull(StateRevision.fromHttpHeaders(headers));
    }

    @Test
    void natsHeadersGiveTheRevision() {
        Headers headers = new Headers()
                .put("X-SC-State-Epoch", "18446744073709551615")
                .put("X-SC-State-Revision", "6");

        assertEquals(new StateRevision(-1, 6), StateRevision.fromNatsHeaders(headers));
    }

    @Test
    void revisionOfANewerEpochIsHigherWhateverItsCount() {
        StateRevision older = new StateRevision(1, 9);
        StateRevision newer = new StateRevision(2, 0);

        assertTrue(newer.compareTo(older) > 0);
    }

    @Test
    void epochAboveTheSignedRangeIsNewer() {
        StateRevision older = new StateRevision(1, 0);
        StateRevision newer = new StateRevision(Long.MIN_VALUE, 0);

        assertTrue(newer.compareTo(older) > 0);
    }

    @Test
    void revisionAboveTheSignedRangeIsHigherInTheSameEpoch() {
        StateRevision lower = new StateRevision(1, 1);
        StateRevision higher = new StateRevision(1, Long.MIN_VALUE);

        assertTrue(higher.compareTo(lower) > 0);
    }

    @Test
    void natsMessageWithoutHeadersGivesNone() {
        assertNull(StateRevision.fromNatsHeaders(null));
    }

    @Test
    void natsHeadersWithoutTheEpochGiveNone() {
        Headers headers = new Headers().put("X-SC-State-Revision", "6");

        assertNull(StateRevision.fromNatsHeaders(headers));
    }
}
