package app.simplecloud.api.internal.event;

import app.simplecloud.api.event.EventApi;
import app.simplecloud.api.event.blueprint.BlueprintEventApi;
import app.simplecloud.api.event.group.GroupEventApi;
import app.simplecloud.api.event.persistentserver.PersistentServerEventApi;
import app.simplecloud.api.event.player.PlayerEventApi;
import app.simplecloud.api.event.server.ServerEventApi;
import app.simplecloud.api.internal.event.blueprint.BlueprintEventApiImpl;
import app.simplecloud.api.internal.event.group.GroupEventApiImpl;
import app.simplecloud.api.internal.event.persistentserver.PersistentServerEventApiImpl;
import app.simplecloud.api.internal.event.player.PlayerEventApiImpl;
import app.simplecloud.api.internal.event.server.ServerEventApiImpl;
import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;
import app.simplecloud.api.player.PlayerApi;
import io.nats.client.Connection;

public class EventApiImpl implements EventApi {

    private final GroupEventApi groupEventApi;
    private final ServerEventApi serverEventApi;
    private final PersistentServerEventApi persistentServerEventApi;
    private final BlueprintEventApi blueprintEventApi;
    private final PlayerEventApi playerEventApi;

    public EventApiImpl(Connection natsClient, String networkId, PlayerApi playerApi, NetworkCopySynchronizer networkCopySynchronizer) {
        // A dispatcher for each kind, so a wait on one kind's event does not hold up the others.
        StateEventDispatcher groupEventDispatcher = new StateEventDispatcher(natsClient, networkCopySynchronizer);
        StateEventDispatcher serverEventDispatcher = new StateEventDispatcher(natsClient, networkCopySynchronizer);
        StateEventDispatcher persistentServerEventDispatcher = new StateEventDispatcher(natsClient, networkCopySynchronizer);
        this.groupEventApi = new GroupEventApiImpl(groupEventDispatcher, networkId);
        this.serverEventApi = new ServerEventApiImpl(serverEventDispatcher, networkId);
        this.persistentServerEventApi = new PersistentServerEventApiImpl(persistentServerEventDispatcher, networkId);
        this.blueprintEventApi = new BlueprintEventApiImpl(natsClient, networkId);
        this.playerEventApi = new PlayerEventApiImpl(natsClient, networkId, playerApi);
    }

    @Override
    public GroupEventApi group() {
        return groupEventApi;
    }

    @Override
    public ServerEventApi server() {
        return serverEventApi;
    }

    @Override
    public PersistentServerEventApi persistentServer() {
        return persistentServerEventApi;
    }

    @Override
    public BlueprintEventApi blueprint() {
        return blueprintEventApi;
    }

    @Override
    public PlayerEventApi player() {
        return playerEventApi;
    }

}

