package app.simplecloud.api.internal.state;

import build.buf.gen.simplecloud.controller.v2.*;
import com.google.protobuf.ByteString;

final class StateFixture {
    static final ByteString GROUP = id(1);
    static final ByteString PERSISTENT = id(2);
    static final ByteString FIRST = id(3);
    static final ByteString SECOND = id(4);

    static ByteString id(int value) {
        byte[] bytes = new byte[16];
        bytes[15] = (byte) value;
        return ByteString.copyFrom(bytes);
    }

    static NetworkState snapshot() {
        var group = StateServerGroup.newBuilder().setId(GROUP).setName("hub").setType("SERVER")
                .setSourceType("blueprint").setBlueprintId(id(5)).addTags("hub")
                .setScalingJson(ByteString.copyFromUtf8("{\"min_servers\":2}"))
                .setPropertiesJson(ByteString.copyFromUtf8("{\"mode\":\"normal\"}")).setContentHash(11);
        var persistent = StatePersistentServer.newBuilder().setId(PERSISTENT).setName("world").setType("SERVER")
                .setSourceType("image").setImage("world:latest").setActive(true).addTags("world").setContentHash(12);
        var first = StateServer.newBuilder().setId(FIRST).setNumericalId(2).setServerGroupId(GROUP)
                .setState("STARTING").setUpdatedAtMicros(123400).setContentHash(13);
        var second = StateServer.newBuilder().setId(SECOND).setNumericalId(1).setPersistentServerId(PERSISTENT)
                .setState("INGAME").setContentHash(14);
        var metrics = StateServerMetrics.newBuilder().setServerId(SECOND).setPlayerCount(9)
                .setLastActivityNanos(123456789).setCpuUsage(0.25);
        return NetworkState.newBuilder().setHistoryId(3).setRevision(5).addServerGroups(group)
                .addPersistentServers(persistent).addServers(second).addServers(first).addMetrics(metrics).build();
    }
}
