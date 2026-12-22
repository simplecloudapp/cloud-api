package app.simplecloud.api.internal.event;

import com.google.protobuf.InvalidProtocolBufferException;

@FunctionalInterface
public interface EventDataHandler {

    void handle(byte[] data) throws InvalidProtocolBufferException;
}
