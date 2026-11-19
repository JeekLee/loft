package com.jeeklee.loft.api.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;

/**
 * The primary backend clock. Production gatheringClock is an alias; e2e alone supplies an isolated gathering
 * clock. Bean-definition overriding is off, so a test pins time
 * with {@code @MockitoBean}/{@code @TestBean} on {@code Clock}, not by declaring another
 * {@code clock} bean.
 */
@Configuration(proxyBeanMethods = false)
public class ClockConfig {

    @Bean({"clock", "gatheringClock"})
    @Primary
    @Profile("!e2e")
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean("clock")
    @Primary
    @Profile("e2e")
    Clock e2eSystemClock() {
        return Clock.systemUTC();
    }
}
