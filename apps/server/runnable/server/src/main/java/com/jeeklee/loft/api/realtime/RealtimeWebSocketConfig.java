package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.api.config.FeatureProperties;
import java.time.Clock;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.security.SecurityProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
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
 * onboarded account (401/403 before the upgrade). The origin is checked first, before the security filter chain too
 * ({@link RealtimeOriginFilter}).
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
            PlaybackRequests playback,
            FeatureProperties features,
            @Value("${loft.realtime.allowed-origins:}") String[] allowedOrigins) {
        this.handler = new RealtimeWebSocketHandler(
                clock,
                connections,
                loginCheck,
                world,
                features.studios(),
                playback::request,
                playback::margin,
                features.friends());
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

    /**
     * The origin check again, in front of Spring Security (its filter runs at {@code
     * SecurityProperties.DEFAULT_FILTER_ORDER}), only for {@code /ws}: a foreign origin is 403 before the login is
     * looked at (Minor 5).
     */
    @Bean
    FilterRegistrationBean<RealtimeOriginFilter> realtimeOriginFilter() {
        FilterRegistrationBean<RealtimeOriginFilter> registration = new FilterRegistrationBean<>(
                new RealtimeOriginFilter(new OriginHandshakeInterceptor(List.of(allowedOrigins)), handler));
        registration.addUrlPatterns(PATH);
        registration.setOrder(SecurityProperties.DEFAULT_FILTER_ORDER - 1);
        return registration;
    }

    @Bean
    ServletServerContainerFactoryBean webSocketContainer() {
        ServletServerContainerFactoryBean container = new ServletServerContainerFactoryBean();
        container.setMaxBinaryMessageBufferSize(MAX_MESSAGE_BYTES);
        container.setMaxTextMessageBufferSize(MAX_MESSAGE_BYTES);
        return container;
    }
}
