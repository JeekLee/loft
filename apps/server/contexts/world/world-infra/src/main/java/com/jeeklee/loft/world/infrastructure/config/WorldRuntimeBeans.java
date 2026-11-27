package com.jeeklee.loft.world.infrastructure.config;

import com.jeeklee.loft.world.application.dto.*;
import com.jeeklee.loft.world.application.port.*;
import com.jeeklee.loft.world.infrastructure.metrics.MicrometerWorldMetrics;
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
            @org.springframework.beans.factory.annotation.Qualifier("worldOutboundExecutor")
                    ExecutorService outboundExecutor,
            Clock clock,
            io.micrometer.core.instrument.MeterRegistry meters,
            StudioBans bans) {
        return new WorldRuntime.Inputs(
                maps.load(),
                properties,
                outbox,
                connections,
                outboundExecutor,
                clock,
                new MicrometerWorldMetrics(meters),
                bans);
    }

    @Bean(destroyMethod = "shutdownNow")
    ExecutorService worldOutboundExecutor() {
        return WorldRuntime.outboundExecutor();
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
