package app.simplecloud.api.stats;

/**
 * Statistics for the whole network, computed by the controller on each request.
 *
 * @param servers           server counts
 * @param players           player counts and capacity
 * @param serverGroups      server group counts
 * @param persistentServers persistent server counts
 * @param serverhosts       serverhost counts and capacity
 * @param resources         allocated and used resources
 * @param health            overall health of the servers
 */
public record CloudStats(
        ServerStats servers,
        PlayerStats players,
        CountStats serverGroups,
        CountStats persistentServers,
        ServerhostStats serverhosts,
        ResourceStats resources,
        HealthStats health) {

    /**
     * Server counts.
     *
     * @param total   the total number of servers, including stopped ones
     * @param active  the number of servers that are not {@code STOPPED}
     * @param byState the number of servers per state
     */
    public record ServerStats(int total, int active, ServersByState byState) {}

    /**
     * The number of servers in each state.
     *
     * @param queued    servers in state {@code QUEUED}
     * @param preparing servers in state {@code PREPARING}
     * @param starting  servers in state {@code STARTING}
     * @param available servers in state {@code AVAILABLE}
     * @param ingame    servers in state {@code INGAME}
     * @param stopping  servers in state {@code STOPPING}
     * @param stopped   servers in state {@code STOPPED}
     */
    public record ServersByState(
            int queued, int preparing, int starting, int available, int ingame, int stopping, int stopped) {}

    /**
     * Player counts.
     *
     * @param online             the number of online players
     * @param capacity           the summed max players of all servers that are not stopped
     * @param utilizationPercent online players relative to capacity, from 0 to 100
     */
    public record PlayerStats(int online, int capacity, double utilizationPercent) {}

    /**
     * Counts for server groups or persistent servers.
     *
     * @param total  the total number
     * @param active the number that are active
     */
    public record CountStats(int total, int active) {}

    /**
     * Serverhost counts.
     *
     * @param total                 the total number of serverhosts
     * @param active                the number of active serverhosts
     * @param totalMemoryCapacityMb the summed memory capacity of all serverhosts in MB
     */
    public record ServerhostStats(int total, int active, int totalMemoryCapacityMb) {}

    /**
     * Resource usage of all servers that are not stopped.
     *
     * @param memoryAllocatedMb the summed max memory of the servers in MB
     * @param memoryUsedMb      the memory used by servers in MB
     * @param averageCpuPercent the average CPU usage of servers with recent metrics, in percent
     */
    public record ResourceStats(int memoryAllocatedMb, double memoryUsedMb, double averageCpuPercent) {}

    /**
     * Overall health of the servers.
     *
     * @param status               {@code operational}, {@code degraded} if less than half of the active servers
     *                             are {@code AVAILABLE} or {@code INGAME}, or {@code down} if no server is active
     * @param healthyServerPercent the share of active servers that are {@code AVAILABLE} or {@code INGAME},
     *                             from 0 to 100
     */
    public record HealthStats(String status, double healthyServerPercent) {}
}
