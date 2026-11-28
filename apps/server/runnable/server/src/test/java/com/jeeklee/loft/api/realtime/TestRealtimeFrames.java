package com.jeeklee.loft.api.realtime;

final class TestRealtimeFrames {
    private TestRealtimeFrames() {}

    static com.jeeklee.loft.protocol.v1.ServerMessage decode(byte[] frame) {
        try {
            return com.jeeklee.loft.protocol.v1.ServerMessage.parseFrom(frame);
        } catch (com.google.protobuf.InvalidProtocolBufferException failure) {
            throw new AssertionError(failure);
        }
    }
}
