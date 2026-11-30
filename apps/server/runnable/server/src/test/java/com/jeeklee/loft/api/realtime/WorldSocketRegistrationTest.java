package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.shared.support.realtime.*;
import com.jeeklee.loft.world.application.dto.WorldSettings;
import com.jeeklee.loft.world.application.service.*;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import com.jeeklee.loft.world.infrastructure.external.realtime.*;
import java.util.ArrayList;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;

class WorldSocketRegistrationTest {
    @Test
    void theRealApiRegistersTheDecoratedTransportSessionThroughThePrimitiveAppPort() {
        var connections = RealtimeTestConnections.inline();
        var socket = mock(WebSocketSession.class);
        when(socket.getId()).thenReturn("socket");
        when(socket.isOpen()).thenReturn(true);
        when(socket.getAttributes())
                .thenReturn(Map.of(RealtimeSessionAttributes.USER_ID, "0190f0f0-0000-7000-8000-000000000001"));
        var sent = new ArrayList<ServerMessage>();
        var delivery = new WorldDelivery(
                WorldSettings.defaults(),
                (session, message) -> sent.add(message),
                session -> {},
                Runnable::run,
                10,
                100);
        var adapter = new WorldClientDeliveryAdapter(
                delivery, connections, new com.jeeklee.loft.shared.support.realtime.RealtimeOutboundRegistry());
        var gateway = new com.jeeklee.loft.world.api.realtime.WorldGateway(
                mock(WorldSessionService.class),
                mock(WorldClientService.class),
                mock(WorldNavigationService.class),
                adapter,
                connections,
                mock(SocketCommandThrottle.class),
                mock(SocketCommandThrottle.class),
                mock(InboundBudget.class));
        try {
            assertThat(connections.session("socket")).isNull();
            var registered = connections.register(socket);
            assertThat(connections.session("socket")).isSameAs(registered);
            gateway.opened(registered);
            assertThat(delivery.outbound().isOpen(new ConnectionId("socket"))).isTrue();
            var frame = ServerMessage.getDefaultInstance();
            adapter.direct("socket", frame.toByteArray());
            assertThat(sent).containsExactly(frame);
            connections.remove(registered);
            gateway.closed(registered);
            assertThat(connections.session("socket")).isNull();
            assertThat(delivery.outbound().isOpen(new ConnectionId("socket"))).isFalse();
        } finally {
            connections.destroy();
        }
    }
}
