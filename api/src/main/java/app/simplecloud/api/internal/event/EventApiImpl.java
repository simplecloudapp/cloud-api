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

    public EventApiImpl(Connection natsClient, String networkId, PlayerApi playerApi, NetworkCopySynchronizer synchronizer) {
        // A wait for a group update must not hold up server events.
        this.groupEventApi = new GroupEventApiImpl(
                new ResourceEvents(natsClient, networkId, "group", synchronizer));
        this.serverEventApi = new ServerEventApiImpl(
                new ResourceEvents(natsClient, networkId, "server", synchronizer));
        this.persistentServerEventApi = new PersistentServerEventApiImpl(
                new ResourceEvents(natsClient, networkId, "persistent-server", synchronizer));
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

