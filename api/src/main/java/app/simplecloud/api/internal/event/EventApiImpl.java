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
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import app.simplecloud.api.player.PlayerApi;

public class EventApiImpl implements EventApi {

    private final GroupEventApi groupEventApi;
    private final ServerEventApi serverEventApi;
    private final PersistentServerEventApi persistentServerEventApi;
    private final BlueprintEventApi blueprintEventApi;
    private final PlayerEventApi playerEventApi;

    public EventApiImpl(NatsClient natsClient, NetworkCopy networkCopy, String networkId, PlayerApi playerApi) {
        EventSubscriber groupEvents = new EventSubscriber(natsClient, networkCopy, networkId, "group");
        EventSubscriber serverEvents = new EventSubscriber(natsClient, networkCopy, networkId, "server");
        EventSubscriber persistentServerEvents =
                new EventSubscriber(natsClient, networkCopy, networkId, "persistent-server");
        EventSubscriber blueprintEvents = new EventSubscriber(natsClient, networkCopy, networkId, "blueprint");
        EventSubscriber playerEvents = new EventSubscriber(natsClient, networkCopy, networkId, "player");
        this.groupEventApi = new GroupEventApiImpl(groupEvents);
        this.serverEventApi = new ServerEventApiImpl(serverEvents);
        this.persistentServerEventApi = new PersistentServerEventApiImpl(persistentServerEvents);
        this.blueprintEventApi = new BlueprintEventApiImpl(blueprintEvents);
        this.playerEventApi = new PlayerEventApiImpl(playerEvents, natsClient, playerApi);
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

