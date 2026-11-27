package com.jeeklee.loft.shared.support.event;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(EventProperties.class)
public class EventConfiguration {
    @org.springframework.context.annotation.Bean
    EventJson eventJson(com.fasterxml.jackson.databind.ObjectMapper objectMapper) {
        return new EventJson(objectMapper);
    }

    @org.springframework.context.annotation.Bean
    EventStore eventStore(
            org.springframework.jdbc.core.JdbcTemplate jdbcTemplate,
            EventJson eventJson,
            EventRegistry eventRegistry,
            EventProperties eventProperties,
            EventMetrics eventMetrics,
            org.springframework.transaction.PlatformTransactionManager transactionManager) {
        return new EventStore(
                jdbcTemplate, eventJson, eventRegistry, eventProperties, eventMetrics, transactionManager);
    }

    @org.springframework.context.annotation.Bean
    BestEffortEvents bestEffortEvents(
            EventRegistry eventRegistry, EventMetrics eventMetrics, EventProperties eventProperties) {
        return new BestEffortEvents(eventRegistry, eventMetrics, eventProperties);
    }
}
