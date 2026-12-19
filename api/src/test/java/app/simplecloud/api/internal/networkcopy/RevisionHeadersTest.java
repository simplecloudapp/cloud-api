package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.web.ApiResponse;
import io.nats.client.Message;
import io.nats.client.impl.Headers;
import io.nats.client.impl.NatsMessage;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RevisionHeadersTest {

    @Test
    void lowerCaseHttpHeadersGiveTheUnsignedRevision() {
        Map<String, List<String>> headers = Map.of(
                "x-sc-state-history", List.of("1"),
                "x-sc-state-revision", List.of("9223372036854775808")
        );

        assertEquals(new StateRevision(1, Long.MIN_VALUE), RevisionHeaders.read(new ApiResponse<>(200, headers)));
    }

    @Test
    void httpHeadersWithoutTheRevisionGiveNone() {
        Map<String, List<String>> headers = Map.of("x-sc-state-history", List.of("1"));

        assertNull(RevisionHeaders.read(new ApiResponse<>(200, headers)));
    }

    @Test
    void httpHeaderThatIsNoNumberGivesNone() {
        Map<String, List<String>> headers = Map.of(
                "x-sc-state-history", List.of("1"),
                "x-sc-state-revision", List.of("six")
        );

        assertNull(RevisionHeaders.read(new ApiResponse<>(200, headers)));
    }

    @Test
    void natsHeadersGiveTheRevision() {
        Headers headers = new Headers()
                .put("X-SC-State-History", "18446744073709551615")
                .put("X-SC-State-Revision", "6");

        assertEquals(new StateRevision(-1, 6), RevisionHeaders.read(messageWithHeaders(headers)));
    }

    @Test
    void natsMessageWithoutHeadersGivesNone() {
        assertNull(RevisionHeaders.read(NatsMessage.builder().subject("event").build()));
    }

    @Test
    void natsHeadersWithoutTheHistoryIdGiveNone() {
        Headers headers = new Headers().put("X-SC-State-Revision", "6");

        assertNull(RevisionHeaders.read(messageWithHeaders(headers)));
    }

    private Message messageWithHeaders(Headers headers) {
        return NatsMessage.builder().subject("event").headers(headers).build();
    }
}
