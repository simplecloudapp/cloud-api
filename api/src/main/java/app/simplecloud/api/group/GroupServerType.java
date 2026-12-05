package app.simplecloud.api.group;

/**
 * Whether servers are game servers or proxies.
 */
public enum GroupServerType {
    /**
     * The controller sent a type this API version doesn't know.
     */
    UNKNOWN_SERVER,

    /**
     * A game server, such as Paper.
     */
    SERVER,

    /**
     * A proxy, such as Velocity. Players connect to the network through it.
     */
    PROXY
}
