package app.simplecloud.api.player;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class ConnectOutcomeTest {

    @ParameterizedTest
    @EnumSource(
            value = ConnectStatus.class,
            names = {"SUCCESS", "ALREADY_CONNECTED"})
    void isConnectedWithPlayerOnTheServerIsTrue(ConnectStatus status) {
        ConnectOutcome outcome = ConnectOutcome.of(status, "lobby-1");

        assertTrue(outcome.isConnected());
    }

    @ParameterizedTest
    @EnumSource(
            value = ConnectStatus.class,
            names = {"SUCCESS", "ALREADY_CONNECTED"},
            mode = EnumSource.Mode.EXCLUDE)
    void isConnectedWithPlayerNotMovedIsFalse(ConnectStatus status) {
        ConnectOutcome outcome = ConnectOutcome.of(status, null);

        assertFalse(outcome.isConnected());
    }
}
