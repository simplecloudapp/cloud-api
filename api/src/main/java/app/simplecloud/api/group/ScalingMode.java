package app.simplecloud.api.group;

/**
 * How the controller decides when to start new servers for a group.
 */
public enum ScalingMode {
    /**
     * Keeps at least {@link ScalingConfig#availableSlots()} free player slots across the group's servers and at
     * least {@link ScalingConfig#minServers()} servers in total.
     */
    SLOTS,

    /**
     * Keeps {@link ScalingConfig#minServers()} free servers. A server counts as free while it is
     * {@link app.simplecloud.api.server.ServerState#AVAILABLE} and below {@link ScalingConfig#playerThreshold()}.
     * Starting servers count as free too. The controller calls this mode {@code SERVERS}.
     */
    PLAYERS,

    /**
     * Not supported by the controller. Creating or updating a group with this mode fails.
     */
    MANUAL
}
