package com.jeeklee.loft.moderation.infrastructure.config;

import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Moderation owns the report location deadline; no external property existed on base. */
@Configuration(proxyBeanMethods = false)
class ReportContextBeans {
    @Bean
    Duration worldLookupWait() {
        return Duration.ofMillis(500);
    }
}
