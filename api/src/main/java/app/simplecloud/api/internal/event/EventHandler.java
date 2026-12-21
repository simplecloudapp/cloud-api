package app.simplecloud.api.internal.event;

import com.google.protobuf.InvalidProtocolBufferException;

@FunctionalInterface
public interface EventHandler {

    void handle(byte[] data) throws InvalidProtocolBufferException;
}
