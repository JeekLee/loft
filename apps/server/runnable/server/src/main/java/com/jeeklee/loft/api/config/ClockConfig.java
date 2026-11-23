package com.jeeklee.loft.api.config;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Fallback;
import org.springframework.context.annotation.Profile;

/**
 * The ordinary backend clock. The qualified gathering bean delegates to the selected clock on use so
 * existing test replacements and primary test fixtures remain effective; e2e alone supplies an isolated mutable gathering clock.
 */
@Configuration(proxyBeanMethods = false)
public class ClockConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean("studioEventClock")
    @Fallback
    @Profile("!e2e")
    Clock studioEventClock(ObjectProvider<Clock> clocks) {
        // Resolve on use: Spring test bean replacement can occur after this factory is instantiated.
        return new Clock() {
            @Override
            public ZoneId getZone() {
                return clocks.getObject().getZone();
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return clocks.getObject().withZone(zone);
            }

            @Override
            public Instant instant() {
                return clocks.getObject().instant();
            }
        };
    }
}
