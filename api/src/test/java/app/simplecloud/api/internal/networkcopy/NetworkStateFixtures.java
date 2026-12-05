package app.simplecloud.api.internal.networkcopy;

import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import com.google.protobuf.ByteString;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * Reads the controller's recorded network state fixtures: a snapshot and the HTTP lists of the same network.
 */
public final class NetworkStateFixtures {

    private NetworkStateFixtures() {
    }

    public static NetworkState readSnapshot(String fixtureCase) {
        try {
            return NetworkState.parseFrom(readBytes(fixtureCase, "network-state.pb"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // The controller's test groups have an empty scaling mode, which the generated group class refuses.
    public static NetworkState readSnapshotWithSlotsForEmptyScalingMode(String fixtureCase) {
        NetworkState snapshot = readSnapshot(fixtureCase);
        NetworkState.Builder changedSnapshot = snapshot.toBuilder().clearServerGroups();
        for (StateServerGroup stateServerGroup : snapshot.getServerGroupsList()) {
            String scalingJson = replaceEmptyScalingModeWithSlots(stateServerGroup.getScalingJson().toStringUtf8());
            StateServerGroup changedStateServerGroup = stateServerGroup.toBuilder()
                    .setScalingJson(ByteString.copyFromUtf8(scalingJson))
                    .build();
            changedSnapshot.addServerGroups(changedStateServerGroup);
        }
        return changedSnapshot.build();
    }

    public static String readText(String fixtureCase, String fileName) {
        return new String(readBytes(fixtureCase, fileName), StandardCharsets.UTF_8);
    }

    public static String replaceEmptyScalingModeWithSlots(String json) {
        return json.replace("\"scaling_mode\":\"\"", "\"scaling_mode\":\"SLOTS\"");
    }

    private static byte[] readBytes(String fixtureCase, String fileName) {
        String path = "/network-state/" + fixtureCase + "/" + fileName;
        try (InputStream stream = NetworkStateFixtures.class.getResourceAsStream(path)) {
            return stream.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
