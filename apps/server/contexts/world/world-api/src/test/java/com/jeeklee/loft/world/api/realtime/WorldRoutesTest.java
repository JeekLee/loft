package com.jeeklee.loft.world.api.realtime;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;

import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.shared.support.realtime.RealtimeRoutes;
import java.util.ArrayList;
import java.util.EnumSet;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;

class WorldRoutesTest {
    @Test
    void ownsEveryWorldBodyExactlyOnceAndLeavesPlaybackAndTransportToTheirOwners() {
        var builder = RealtimeRoutes.builder();
        var received = new ArrayList<ClientMessage.BodyCase>();
        WorldGateway.registerRoutes(builder, (socket, message) -> received.add(message.getBodyCase()));
        builder.register(ClientMessage.BodyCase.REQUEST_PLAYBACK, (socket, message) -> {});
        builder.register(ClientMessage.BodyCase.PERFORM_MARGIN_REPORT, (socket, message) -> {});
        var routes = builder.build();
        var socket = mock(WebSocketSession.class);
        for (var field : ClientMessage.getDescriptor().getFields()) {
            if (field.getContainingOneof() == null) continue;
            var message = ClientMessage.newBuilder();
            message.setField(field, message.newBuilderForField(field).build());
            assertThat(routes.dispatch(socket, message.build()))
                    .isEqualTo(message.getBodyCase() != ClientMessage.BodyCase.PING);
        }
        var expected = EnumSet.allOf(ClientMessage.BodyCase.class);
        expected.removeAll(EnumSet.of(
                ClientMessage.BodyCase.PING,
                ClientMessage.BodyCase.BODY_NOT_SET,
                ClientMessage.BodyCase.REQUEST_PLAYBACK,
                ClientMessage.BodyCase.PERFORM_MARGIN_REPORT));
        assertThat(received).containsExactlyInAnyOrderElementsOf(expected);
        assertThatThrownBy(() -> WorldGateway.registerRoutes(builder, (ignored, message) -> {}))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Duplicate realtime body");
    }
}
