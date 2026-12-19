package app.simplecloud.api.internal.networkcopy;

import com.google.protobuf.ByteString;
import org.junit.jupiter.api.Test;

import static app.simplecloud.api.internal.networkcopy.TestStates.CREATED_AT_MICROS;
import static app.simplecloud.api.internal.networkcopy.TestStates.batch;
import static app.simplecloud.api.internal.networkcopy.TestStates.id;
import static app.simplecloud.api.internal.networkcopy.TestStates.server;
import static app.simplecloud.api.internal.networkcopy.TestStates.snapshot;
import static build.buf.gen.simplecloud.controller.v2.StateCopyMode.STATE_COPY_MODE_ANSWER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StateMessagesTest {

    @Test
    void formatsTimestampsAsTheHttpApiDoesWithOnlyTheFractionDigitsNeeded() throws Exception {
        byte[] body = snapshot(STATE_COPY_MODE_ANSWER, 1)
                .addServers(server(id(1))
                        .setCreatedAtMicros(CREATED_AT_MICROS)
                        .setUpdatedAtMicros(CREATED_AT_MICROS + 120_000))
                .build().toByteArray();

        ServerItem server = StateMessages.readSnapshot(body).servers().getFirst();

        assertEquals("2026-01-01T00:00:00Z", server.createdAt());
        assertEquals("2026-01-01T00:00:00.12Z", server.updatedAt());
    }

    @Test
    void readsAnIdThatIsNotSixteenBytesAsUnreadable() {
        byte[] body = batch(1, 2).addDeletedServerIds(ByteString.copyFromUtf8(id(1))).build().toByteArray();

        assertThrows(UnreadableStateException.class, () -> StateMessages.readBatch(body));
    }
}
