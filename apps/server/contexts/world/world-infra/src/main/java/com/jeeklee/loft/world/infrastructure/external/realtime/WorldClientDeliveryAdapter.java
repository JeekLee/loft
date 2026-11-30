package com.jeeklee.loft.world.infrastructure.external.realtime;

import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.shared.support.realtime.*;
import com.jeeklee.loft.world.application.dto.WorldStage;
import com.jeeklee.loft.world.application.port.*;
import com.jeeklee.loft.world.application.port.WorldWireDelivery.Fence;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.exception.WorldErrorCode;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import java.util.function.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;

@Component
@RequiredArgsConstructor
public class WorldClientDeliveryAdapter implements WorldClientDelivery, WorldWireDelivery {
    private final WorldDelivery worldDelivery;
    private final RealtimeConnections realtimeConnections;
    private final RealtimeOutboundRegistry realtimeOutboundRegistry;

    @Override
    public @org.jspecify.annotations.Nullable Fence fence(String connection) {
        return worldDelivery.outbound().fence(new ConnectionId(connection));
    }

    @Override
    public void direct(String connection, WorldWireDelivery.Fence fence, byte[] frame) {
        worldDelivery.outbound().direct(new ConnectionId(connection), fence, message(frame));
    }

    @Override
    public void open(String connection, String user) {
        WebSocketSession socket = realtimeConnections.session(connection);
        if (socket != null) {
            worldDelivery.outbound().open(socket, new ParticipantId(user));
            realtimeOutboundRegistry.register(connection, user, frame -> direct(connection, frame));
        }
    }

    @Override
    public void closed(String connection) {
        realtimeOutboundRegistry.remove(connection);
        worldDelivery.outbound().closed(new ConnectionId(connection));
    }

    @Override
    public void replace(String previous, String current) {
        worldDelivery.outbound().replace(new ConnectionId(previous), new ConnectionId(current));
        var socket = worldDelivery.outbound().socket(new ConnectionId(previous));
        if (socket != null) realtimeConnections.close(socket, RealtimeConnections.REPLACED);
    }

    @Override
    public void close(String connection, Closure cause) {
        var socket = worldDelivery.outbound().socket(new ConnectionId(connection));
        if (socket == null) return;
        switch (cause) {
            case UNAUTHENTICATED -> realtimeConnections.close(socket);
            case SERVER_ERROR -> realtimeConnections.close(socket, CloseStatus.SERVER_ERROR);
            case OVERLOADED -> realtimeConnections.close(socket, RealtimeConnections.OVERLOADED);
        }
    }

    @Override
    public void error(String connection, ErrorCode error) {
        worldDelivery
                .outbound()
                .direct(
                        new ConnectionId(connection),
                        error instanceof WorldErrorCode code
                                ? worldDelivery.messages().error(code)
                                : ServerMessages.error(error));
    }

    @Override
    public void rejected(String connection, ErrorCode error) {
        worldDelivery.outbound().reply(new ConnectionId(connection), new WorldReply.Rejected(error));
    }

    @Override
    public void onJoinRefused(BiConsumer<String, String> handler) {
        worldDelivery.onJoinRefused((user, connection) -> handler.accept(user.value(), connection.value()));
    }

    @Override
    public void direct(String connection, byte[] frame) {
        worldDelivery.outbound().direct(new ConnectionId(connection), message(frame));
    }

    @Override
    public int toUser(String user, byte[] frame) {
        return worldDelivery.outbound().toUser(new ParticipantId(user), message(frame));
    }

    @Override
    public void toAll(byte[] frame) {
        worldDelivery.outbound().toAll(message(frame));
    }

    @Override
    public void onBaseline(BiConsumer<String, String> handler) {
        worldDelivery.onBaseline((user, connection) -> handler.accept(user.value(), connection.value()));
    }

    @Override
    public void onStage(Consumer<WorldStage> handler) {
        worldDelivery.onStageChange(c -> handler.accept(new WorldStage(
                c.kind().name(), c.studioId(), c.itemId(), c.performer().value())));
    }

    private static ServerMessage message(byte[] bytes) {
        try {
            return ServerMessage.parseFrom(bytes);
        } catch (com.google.protobuf.InvalidProtocolBufferException failure) {
            throw new IllegalArgumentException("Invalid encoded server frame", failure);
        }
    }
}
