package com.jeeklee.loft.api.realtime;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Remaining 500 ms lookup setting for the moderation adapter in PR 10. The runtime and its published audience/occupancy
 * beans are owned by world infrastructure; this composition root never reaches the execution host.
 */
@Configuration(proxyBeanMethods = false)
class WorldAudienceBeans {

    @Bean
    java.time.Duration worldLookupWait() {
        return java.time.Duration.ofMillis(500);
    }
}
