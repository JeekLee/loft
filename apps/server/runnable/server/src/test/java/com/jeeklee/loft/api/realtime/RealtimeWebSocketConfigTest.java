package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.jeeklee.loft.identity.api.support.IdentityFixtures;
import com.jeeklee.loft.playback.api.realtime.*;
import com.jeeklee.loft.shared.support.realtime.RealtimeHandshakeInterceptor;
import com.jeeklee.loft.shared.support.realtime.RealtimeWebSocketConfig;
import com.jeeklee.loft.shared.support.security.realtime.RealtimeLoginCheck;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.handler.SimpleUrlHandlerMapping;
import org.springframework.web.socket.config.annotation.ServletWebSocketHandlerRegistry;
import org.springframework.web.socket.server.support.OriginHandshakeInterceptor;
import org.springframework.web.socket.server.support.WebSocketHttpRequestHandler;

class RealtimeWebSocketConfigTest {

    /** Review U5 M6: a cross-origin handshake is refused before the auth interceptor looks anything up. */
    @Test
    void originIsCheckedBeforeTheAuthInterceptor() {
        RealtimeHandshakeInterceptor auth = mock(RealtimeHandshakeInterceptor.class);
        RealtimeWebSocketConfig config = new RealtimeWebSocketConfig(
                TestRealtimeBeans.handler(
                        IdentityFixtures.CLOCK,
                        RealtimeTestConnections.inline(),
                        mock(RealtimeLoginCheck.class),
                        mock(WorldGateway.class),
                        mock(PlaybackRequests.class)::request,
                        mock(PlaybackRequests.class)::margin),
                auth,
                new String[] {"https://loft.example"});
        ServletWebSocketHandlerRegistry registry = new ServletWebSocketHandlerRegistry();

        config.registerWebSocketHandlers(registry);

        SimpleUrlHandlerMapping mapping = (SimpleUrlHandlerMapping) registry.getHandlerMapping();
        WebSocketHttpRequestHandler ws =
                (WebSocketHttpRequestHandler) mapping.getUrlMap().get("/ws");
        assertThat(ws).isNotNull();
        var interceptors = ws.getHandshakeInterceptors();
        assertThat(interceptors.get(0)).isInstanceOf(OriginHandshakeInterceptor.class);
        assertThat(((OriginHandshakeInterceptor) interceptors.get(0)).getAllowedOrigins())
                .containsExactly("https://loft.example");
        assertThat(interceptors.indexOf(auth)).isEqualTo(1);
    }
}
