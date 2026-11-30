package com.jeeklee.loft.playback.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.playback.application.service.PlaybackRealtimeService;
import com.jeeklee.loft.protocol.v1.*;
import com.jeeklee.loft.shared.support.realtime.*;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;

class PlaybackRoutesTest {
    @Test
    void oneRegistrarOwnsBothPlaybackBodyCasesAndPassesPrimitiveInputs() {
        var service = mock(PlaybackRealtimeService.class);
        var requests = new PlaybackRequests(service);
        var routes = RealtimeRoutes.builder();
        requests.register(routes);
        assertThatThrownBy(() -> requests.register(routes)).isInstanceOf(IllegalStateException.class);
        for (var body : ClientMessage.BodyCase.values()) {
            if (body != ClientMessage.BodyCase.PING
                    && body != ClientMessage.BodyCase.BODY_NOT_SET
                    && body != ClientMessage.BodyCase.REQUEST_PLAYBACK
                    && body != ClientMessage.BodyCase.PERFORM_MARGIN_REPORT)
                routes.register(body, (socket, message) -> {});
        }
        var registered = routes.build();
        var socket = mock(WebSocketSession.class);
        when(socket.getId()).thenReturn("connection");
        when(socket.getAttributes()).thenReturn(Map.of(RealtimeSessionAttributes.USER_ID, "user"));
        assertThat(registered.dispatch(
                        socket,
                        ClientMessage.newBuilder()
                                .setRequestPlayback(RequestPlayback.getDefaultInstance())
                                .build()))
                .isTrue();
        assertThat(registered.dispatch(
                        socket,
                        ClientMessage.newBuilder()
                                .setPerformMarginReport(PerformMarginReport.newBuilder()
                                        .setItemId("item")
                                        .setChunks(-1)
                                        .setLateChunks(-1)
                                        .setMinMarginMs(-10)
                                        .setP01MarginMs(30))
                                .build()))
                .isTrue();
        verify(service).request("user", "connection");
        verify(service).margin("user", "connection", "item", 4294967295L, 4294967295L, -10, 30);
    }
}
