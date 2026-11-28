package com.jeeklee.loft.world.api.config;

import com.jeeklee.loft.shared.support.realtime.*;
import com.jeeklee.loft.world.api.realtime.WorldGateway;
import java.time.Clock;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
class WorldRealtimeBeans {
    @Bean
    SocketCommandThrottle worldQueries(Clock clock) {
        return new SocketCommandThrottle(WorldGateway.QUERIES_PER_SECOND, clock);
    }

    @Bean
    SocketCommandThrottle worldJoins(Clock clock) {
        return new SocketCommandThrottle(WorldGateway.JOINS_PER_SECOND, clock);
    }

    @Bean
    InboundBudget inboundBudget(RealtimeProperties p, Clock clock) {
        return InboundBudget.create(p.inboundFramesPerSecond(), p.inboundBurst(), p.inboundAbuseCloseAfter(), clock);
    }
}
