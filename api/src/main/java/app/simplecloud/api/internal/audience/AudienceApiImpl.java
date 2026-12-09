package app.simplecloud.api.internal.audience;

import app.simplecloud.api.audience.AudienceApi;
import app.simplecloud.api.internal.integration.adventure.RemoteAudience;
import io.nats.client.Connection;
import net.kyori.adventure.audience.Audience;

import java.util.UUID;

public final class AudienceApiImpl implements AudienceApi {

    private final RemoteAudience.Builder audiences;

    public AudienceApiImpl(Connection nats, String networkId) {
        this.audiences = RemoteAudience.builder(nats, networkId);
    }

    @Override
    public Audience player(UUID uniqueId) {
        return audiences.forPlayer(uniqueId);
    }

    @Override
    public Audience server(String serverId) {
        return audiences.forServer(serverId);
    }

    @Override
    public Audience group(String groupName) {
        return audiences.forGroup(groupName);
    }

    @Override
    public Audience persistentServer(String name) {
        return audiences.forGroup(name);
    }
}
