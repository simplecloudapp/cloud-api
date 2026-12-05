package app.simplecloud.api.presence;

import java.util.Collection;

/**
 * Supplies the current set of players connected through a proxy.
 */
public interface ProxyPresencePlayerProvider {

    /**
     * Returns the players connected to this proxy right now.
     *
     * @return the connected players
     */
    Collection<ProxyPresencePlayer> getProxyPresencePlayers();
}
