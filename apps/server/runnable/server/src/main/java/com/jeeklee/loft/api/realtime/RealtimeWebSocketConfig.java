package com.jeeklee.loft.api.realtime;

import java.time.Clock;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;
import org.springframework.web.socket.server.support.OriginHandshakeInterceptor;

/**
 * Registers the realtime endpoint at {@code /ws}. Frames are binary protobuf, at most 64 KB. Same-origin
 * handshakes are always accepted; {@code loft.realtime.allowed-origins} adds cross-origin ones. It is
 * empty by default; the {@code dev} profile adds the Vite dev origin (the dev server proxies with its
 * own origin) and production sets exactly the public origin. {@link RealtimeHandshakeInterceptor} admits only an
 * onboarded account (401/403 before the upgrade).
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSocket
@EnableConfigurationProperties(RealtimeProperties.class)
public class RealtimeWebSocketConfig implements WebSocketConfigurer {

    static final String PATH = "/ws";
    static final int MAX_MESSAGE_BYTES = 64 * 1024;

    private final RealtimeWebSocketHandler handler;
    private final RealtimeHandshakeInterceptor handshakeInterceptor;
    private final String[] allowedOrigins;

    RealtimeWebSocketConfig(
            Clock clock,
            RealtimeConnections connections,
            RealtimeHandshakeInterceptor handshakeInterceptor,
            RealtimeLoginCheck loginCheck,
            WorldGateway world,
            @Value("${loft.realtime.allowed-origins:}") String[] allowedOrigins) {
        this.handler = new RealtimeWebSocketHandler(clock, connections, loginCheck, world);
        this.handshakeInterceptor = handshakeInterceptor;
        this.allowedOrigins = allowedOrigins;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        // Origin first: a cross-origin handshake is refused (403) before any session or account lookup. Spring
        // appends its own origin interceptor (from setAllowedOrigins, same list) after the registered ones; it is
        // kept because without it Spring would add a same-origin-only one.
        registry.addHandler(handler, PATH)
                .addInterceptors(new OriginHandshakeInterceptor(List.of(allowedOrigins)), handshakeInterceptor)
                .setAllowedOrigins(allowedOrigins);
    }

    @Bean
    ServletServerContainerFactoryBean webSocketContainer() {
        ServletServerContainerFactoryBean container = new ServletServerContainerFactoryBean();
        container.setMaxBinaryMessageBufferSize(MAX_MESSAGE_BYTES);
        container.setMaxTextMessageBufferSize(MAX_MESSAGE_BYTES);
        return container;
    }
}
