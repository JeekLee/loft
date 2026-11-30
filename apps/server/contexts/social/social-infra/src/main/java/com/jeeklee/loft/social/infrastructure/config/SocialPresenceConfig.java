package com.jeeklee.loft.social.infrastructure.config;

import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class SocialPresenceConfig {
    @Bean
    Duration socialWorldLookupWait() {
        return Duration.ofMillis(500);
    }
}
