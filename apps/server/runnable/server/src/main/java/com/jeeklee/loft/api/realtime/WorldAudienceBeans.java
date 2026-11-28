package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.world.api.internal.WorldAccess;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Remaining protocol and cross-context adapter wiring for PR 5. The runtime and its published audience/occupancy
 * beans are owned by world infrastructure; this composition root never reaches the execution host.
 */
@Configuration(proxyBeanMethods = false)
class WorldAudienceBeans {

    @Bean
    PlaybackMessages playbackMessages(WorldAccess world) {
        return new PlaybackMessages(world.worldId(), world.hallFloor());
    }

    @Bean
    java.time.Duration worldLookupWait() {
        return java.time.Duration.ofMillis(500);
    }
}
