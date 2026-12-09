package app.simplecloud.api.player;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * How a connect from {@link PlayerApi#connectTo(java.util.UUID, ConnectTarget)} ended, and on which server.
 *
 * @param status how the connect ended
 * @param serverName the cloud name of the server the controller last tried, such as {@code lobby-1}. For a group,
 *     this is the server the controller picked. Null when no server was tried, and always for a target from
 *     {@link ConnectTarget#registeredServerName(String)}, because it doesn't go through the controller
 */
public record ConnectOutcome(ConnectStatus status, @Nullable String serverName) {

    public ConnectOutcome {
        Objects.requireNonNull(status, "status");
    }

    /**
     * Creates an outcome, for example for a test double.
     *
     * @param status how the connect ended
     * @param serverName the cloud name of the server the connect was last tried on, or null
     * @return the outcome
     */
    public static ConnectOutcome of(ConnectStatus status, @Nullable String serverName) {
        return new ConnectOutcome(status, serverName);
    }

    /**
     * @deprecated use {@link #status()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public ConnectStatus getStatus() {
        return status;
    }

    /**
     * @deprecated use {@link #serverName()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable String getServerName() {
        return serverName;
    }

    /**
     * Returns whether the player is on the target server now: true for {@link ConnectStatus#SUCCESS} and
     * {@link ConnectStatus#ALREADY_CONNECTED}.
     *
     * @return true if the player is on the target server
     */
    public boolean isConnected() {
        return status == ConnectStatus.SUCCESS || status == ConnectStatus.ALREADY_CONNECTED;
    }
}
