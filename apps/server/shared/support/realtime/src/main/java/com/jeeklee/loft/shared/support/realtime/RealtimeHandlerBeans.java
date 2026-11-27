package com.jeeklee.loft.shared.support.realtime;

import java.time.Clock;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** BC handlers contribute routes without a transport dependency on their implementation modules. */
@Configuration(proxyBeanMethods = false)
class RealtimeHandlerBeans {
    @Bean
    RealtimeRoutes realtimeRoutes(List<RealtimeRouteRegistrar> registrars) {
        var routes = RealtimeRoutes.builder();
        registrars.forEach(registrar -> registrar.register(routes));
        return routes.build();
    }

    @Bean
    RealtimeWebSocketHandler realtimeWebSocketHandler(
            Clock clock,
            RealtimeConnections connections,
            RealtimeLoginValidator login,
            RealtimeLifecycle lifecycle,
            RealtimeRoutes routes) {
        return new RealtimeWebSocketHandler(clock, connections, login, lifecycle, routes);
    }
}
