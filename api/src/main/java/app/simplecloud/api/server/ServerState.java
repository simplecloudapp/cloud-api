package app.simplecloud.api.server;

import app.simplecloud.api.web.models.ModelsPatchServerRequest;
import app.simplecloud.api.web.models.ModelsServerSummary;

/**
 * The lifecycle state of a server.
 */
public enum ServerState {
    /**
     * A state this version doesn't know. It can't be used as a filter or set on a server.
     */
    UNKNOWN_STATE,

    /**
     * The controller created the server but has not sent the start to a serverhost yet.
     */
    QUEUED,

    /**
     * The serverhost downloads and copies the server files.
     */
    PREPARING,

    /**
     * The server process runs but has not reported that it is ready.
     */
    STARTING,

    /**
     * The server is ready for players. Only servers in this state are picked when a player connects to a group
     * or persistent server.
     */
    AVAILABLE,

    /**
     * The server runs a game and should get no new players. Plugins set this state themselves, for example when
     * a round starts. The controller doesn't send players here, and with {@link
     * app.simplecloud.api.group.ScalingMode#PLAYERS} it doesn't count the server as free, so it may start another.
     */
    INGAME,

    /**
     * The server was told to stop and is shutting down.
     */
    STOPPING,

    /**
     * The server process has ended and the serverhost removes its files. Afterwards the controller deletes the
     * server and publishes a {@link app.simplecloud.api.event.server.ServerDeletedEvent}.
     */
    CLEANUP,

    /**
     * The server has stopped.
     */
    STOPPED;

    public static ServerState parse(String state) {
        return ServerState.valueOf(state.toUpperCase().replace("SERVER_STATE_", ""));
    }
    
    public static ServerState parse(ModelsServerSummary.StateEnum state) {
        return parse(state.toString());
    }

    public static ServerState parse(ModelsPatchServerRequest.StateEnum state) {
        return parse(state.toString());
    }
}
