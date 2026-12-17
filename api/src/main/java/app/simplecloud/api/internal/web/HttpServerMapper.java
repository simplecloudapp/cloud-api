package app.simplecloud.api.internal.web;

import app.simplecloud.api.internal.model.ServerDetails;
import app.simplecloud.api.internal.model.ServerImpl;
import app.simplecloud.api.internal.model.ServerMetrics;
import app.simplecloud.api.server.ServerState;
import app.simplecloud.api.web.models.ModelsServerSummary;
import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;

public final class HttpServerMapper {
    private HttpServerMapper() {
    }

    public static ServerImpl fromSummary(ModelsServerSummary summary) {
        var details = new ServerDetails(
                summary.getServerId(),
                summary.getNetworkId(),
                summary.getNumericalId(),
                summary.getServerGroupId(),
                summary.getPersistentServerId(),
                summary.getServerhostId(),
                summary.getIp(),
                summary.getPort(),
                summary.getMinMemory(),
                summary.getMaxMemory(),
                summary.getMaxPlayers(),
                summary.getState() == null ? null : ServerState.parse(summary.getState()),
                summary.getProperties(),
                summary.getCreatedAt(),
                summary.getUpdatedAt()
        );
        var metrics = new ServerMetrics(
                summary.getPlayerCount(),
                toDouble(summary.getCpuUsage()),
                toDouble(summary.getMemoryUsage()),
                summary.getLastActivity()
        );
        var group = summary.getServerGroup();
        var persistentServer = summary.getPersistentServer();
        return new ServerImpl(
                details,
                metrics,
                group == null ? null : HttpGroupMapper.fromInfo(group),
                persistentServer == null ? null : HttpPersistentServerMapper.fromInfo(persistentServer)
        );
    }

    private static @Nullable Double toDouble(@Nullable BigDecimal value) {
        return value == null ? null : value.doubleValue();
    }
}
