package com.jeeklee.loft.world.infrastructure.config;

import com.jeeklee.loft.shared.support.realtime.RealtimeConnections;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
class WorldDeliveryBeans {
    @Bean
    com.jeeklee.loft.world.infrastructure.external.realtime.WorldDelivery worldDelivery(
            com.jeeklee.loft.world.application.port.WorldDeliverySettings settings,
            RealtimeConnections connections,
            com.jeeklee.loft.world.application.port.WorldDeliveryExecutor io) {
        return new com.jeeklee.loft.world.infrastructure.external.realtime.WorldDelivery(
                com.jeeklee.loft.world.application.dto.WorldSettings.defaults(),
                connections::send,
                socket -> connections.close(socket, org.springframework.web.socket.CloseStatus.SESSION_NOT_RELIABLE),
                io::execute,
                settings.resyncDepth(),
                settings.closeDepth());
    }

    @Bean
    com.jeeklee.loft.world.infrastructure.external.realtime.WorldOutbound worldOutbound(
            com.jeeklee.loft.world.infrastructure.external.realtime.WorldDelivery delivery) {
        return delivery.outbound();
    }

    @Bean
    org.springframework.beans.factory.InitializingBean worldResync(
            com.jeeklee.loft.world.infrastructure.external.realtime.WorldDelivery delivery,
            com.jeeklee.loft.world.application.service.WorldFacade facade) {
        return () -> delivery.onResync(
                (user, connection) -> facade.tell(new com.jeeklee.loft.world.application.dto.WorldInput.RequestSnapshot(
                        user.value(), connection.value())));
    }
}
