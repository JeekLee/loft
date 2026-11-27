package com.jeeklee.loft.shared.support.realtime;

import com.jeeklee.loft.protocol.v1.ClientMessage;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import org.springframework.web.socket.WebSocketSession;

/** Immutable envelope dispatch table, constructed once before the WebSocket endpoint starts. */
public final class RealtimeRoutes {
    private final Map<ClientMessage.BodyCase, BiConsumer<WebSocketSession, ClientMessage>> handlers;

    private RealtimeRoutes(Map<ClientMessage.BodyCase, BiConsumer<WebSocketSession, ClientMessage>> handlers) {
        this.handlers = Map.copyOf(handlers);
    }
    /** False for an unregistered/unknown body; the transport answers COM-400 with seq zero. */
    public boolean dispatch(WebSocketSession socket, ClientMessage message) {
        var handler = handlers.get(message.getBodyCase());
        if (handler == null) return false;
        handler.accept(socket, message);
        return true;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private final Map<ClientMessage.BodyCase, BiConsumer<WebSocketSession, ClientMessage>> handlers =
                new EnumMap<>(ClientMessage.BodyCase.class);

        private Builder() {}

        public Builder register(ClientMessage.BodyCase body, BiConsumer<WebSocketSession, ClientMessage> handler) {
            if (body == ClientMessage.BodyCase.PING || body == ClientMessage.BodyCase.BODY_NOT_SET) {
                throw new IllegalArgumentException("Transport-owned body: " + body);
            }
            if (handlers.putIfAbsent(body, Objects.requireNonNull(handler)) != null) {
                throw new IllegalStateException("Duplicate realtime body: " + body);
            }
            return this;
        }

        public RealtimeRoutes build() {
            for (var body : ClientMessage.BodyCase.values()) {
                if (body != ClientMessage.BodyCase.PING
                        && body != ClientMessage.BodyCase.BODY_NOT_SET
                        && !handlers.containsKey(body)) {
                    throw new IllegalStateException("Missing realtime body: " + body);
                }
            }
            return new RealtimeRoutes(handlers);
        }
    }
}
