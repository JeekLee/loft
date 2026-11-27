package com.jeeklee.loft.world.infrastructure.config;

import com.jeeklee.loft.world.application.dto.*;
import com.jeeklee.loft.world.application.port.*;
import com.jeeklee.loft.world.infrastructure.metrics.MicrometerWorldMetrics;
import com.jeeklee.loft.world.infrastructure.runtime.WorldOutboundPool;
import com.jeeklee.loft.world.infrastructure.runtime.WorldRuntime;
import java.time.Clock;
import java.util.concurrent.*;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
class WorldRuntimeBeans {
    @Bean
    WorldRuntime.Inputs worldRuntimeInputs(
            FloorMaps maps,
            WorldProperties properties,
            WorldOutbox outbox,
            WorldConnections connections,
            WorldOutboundPool outboundPool,
            Clock clock,
            io.micrometer.core.instrument.MeterRegistry meters,
            StudioBans bans) {
        return new WorldRuntime.Inputs(
                maps.load(),
                properties,
                outbox,
                connections,
                outboundPool.executor(),
                clock,
                new MicrometerWorldMetrics(meters),
                bans);
    }

    @Bean
    WorldOutboundPool worldOutboundExecutor() {
        return new WorldOutboundPool();
    }

    @Bean
    AudienceDirectory worldAudienceDirectory(WorldExecution world) {
        return world.audience();
    }

    @Bean
    OccupancyFeed worldOccupancyFeed(WorldExecution world) {
        return world.occupancy();
    }
}
