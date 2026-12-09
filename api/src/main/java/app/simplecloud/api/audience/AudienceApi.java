package app.simplecloud.api.audience;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.server.Server;
import net.kyori.adventure.audience.Audience;

import java.util.UUID;

/**
 * API for sending Adventure content, such as messages, titles, sounds and boss bars, to players anywhere in the
 * network.
 */
public interface AudienceApi {

    /**
     * Returns an audience for a single player, on whatever server the player is.
     *
     * @param uniqueId the player's unique ID
     * @return the player's audience
     */
    Audience player(UUID uniqueId);

    /**
     * Returns an audience for every player on a server.
     *
     * @param serverId the server's ID
     * @return the server's audience
     */
    Audience server(String serverId);

    /**
     * Returns an audience for every player on a server.
     *
     * @param server the server
     * @return the server's audience
     */
    default Audience server(Server server) {
        return server(server.getServerId());
    }

    /**
     * Returns an audience for every player on the servers of a group.
     *
     * @param groupName the group's name
     * @return the group's audience
     */
    Audience group(String groupName);

    /**
     * Returns an audience for every player on the servers of a group.
     *
     * @param group the group
     * @return the group's audience
     */
    default Audience group(Group group) {
        return group(group.getName());
    }

    /**
     * Returns an audience for every player on a persistent server.
     *
     * @param name the persistent server's name
     * @return the persistent server's audience
     */
    Audience persistentServer(String name);

    /**
     * Returns an audience for every player on a persistent server.
     *
     * @param persistentServer the persistent server
     * @return the persistent server's audience
     */
    default Audience persistentServer(PersistentServer persistentServer) {
        return persistentServer(persistentServer.getName());
    }
}
