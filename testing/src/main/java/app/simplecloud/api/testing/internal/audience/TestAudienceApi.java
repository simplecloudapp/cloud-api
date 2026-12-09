package app.simplecloud.api.testing.internal.audience;

import app.simplecloud.api.audience.AudienceApi;
import app.simplecloud.api.testing.internal.CloudState;
import app.simplecloud.api.testing.internal.player.PlayerData;
import app.simplecloud.api.testing.internal.server.ServerData;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.audience.ForwardingAudience;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Predicate;

public final class TestAudienceApi implements AudienceApi {

    private final CloudState cloud;

    public TestAudienceApi(CloudState cloud) {
        this.cloud = cloud;
    }

    @Override
    public Audience player(UUID uniqueId) {
        return onlinePlayers(player -> player.id.equals(uniqueId));
    }

    @Override
    public Audience server(String serverId) {
        return playersOn(server -> server.id.equals(serverId));
    }

    @Override
    public Audience group(String groupName) {
        return playersOn(server -> server.group != null && server.group.name.equals(groupName));
    }

    @Override
    public Audience persistentServer(String name) {
        return playersOn(server -> server.persistent != null && server.persistent.name.equals(name));
    }

    private Audience playersOn(Predicate<ServerData> target) {
        return onlinePlayers(player -> isTarget(player.proxy, target) || isTarget(player.server, target));
    }

    private static boolean isTarget(@Nullable ServerData server, Predicate<ServerData> target) {
        return server != null && target.test(server);
    }

    private Audience onlinePlayers(Predicate<PlayerData> filter) {
        ForwardingAudience audience = () -> cloud.read(() -> cloud.players(null).stream()
                .filter(PlayerData::online)
                .filter(filter)
                .map(cloud::handle)
                .toList());
        return audience;
    }
}
