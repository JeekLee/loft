package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.jeeklee.loft.identity.api.support.IdentityFixtures;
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
                IdentityFixtures.CLOCK,
                RealtimeTestConnections.inline(),
                auth,
                mock(RealtimeLoginCheck.class),
                mock(WorldGateway.class),
                mock(PlaybackRequests.class),
                new com.jeeklee.loft.api.config.FeatureProperties(false, false, false, false),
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
