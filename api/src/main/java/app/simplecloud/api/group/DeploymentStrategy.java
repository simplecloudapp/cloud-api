package app.simplecloud.api.group;

/**
 * Which serverhosts may run the servers of a group.
 */
public enum DeploymentStrategy {
    /**
     * Only the listed hosts run servers. Hosts with a higher {@link DeploymentHost#priority()} are tried first.
     */
    WHITELIST,

    /**
     * All hosts except the listed ones run servers.
     */
    BLACKLIST
}
