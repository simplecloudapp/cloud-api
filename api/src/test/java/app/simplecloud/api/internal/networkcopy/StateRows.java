package app.simplecloud.api.internal.networkcopy;

import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import com.google.protobuf.ByteString;

import java.nio.ByteBuffer;
import java.util.UUID;

/** Builds rows as the controller sends them, with only the columns that every row has. */
public final class StateRows {

    private StateRows() {
    }

    /** Creates an ID that ends with the number, such as 00000000-0000-0000-0000-000000000007. */
    public static String createId(int number) {
        return new UUID(0, number).toString();
    }

    public static ByteString encodeId(String id) {
        UUID uuid = UUID.fromString(id);
        ByteBuffer bytes = ByteBuffer.allocate(16);
        bytes.putLong(uuid.getMostSignificantBits());
        bytes.putLong(uuid.getLeastSignificantBits());
        return ByteString.copyFrom(bytes.flip());
    }

    public static StateServer.Builder createServer(int id, int numericalId) {
        return StateServer.newBuilder()
                .setId(encodeId(createId(id)))
                .setNumericalId(numericalId)
                .setState("AVAILABLE")
                .setPropertiesJson(ByteString.copyFromUtf8("{}"));
    }

    public static StateServerGroup.Builder createGroup(int id, String name) {
        return StateServerGroup.newBuilder()
                .setId(encodeId(createId(id)))
                .setName(name)
                .setType("SERVER")
                .setSourceType("image")
                .setPropertiesJson(ByteString.copyFromUtf8("{}"));
    }

    public static StatePersistentServer.Builder createPersistentServer(int id, String name) {
        return StatePersistentServer.newBuilder()
                .setId(encodeId(createId(id)))
                .setName(name)
                .setType("SERVER")
                .setSourceType("image")
                .setPropertiesJson(ByteString.copyFromUtf8("{}"));
    }
}
