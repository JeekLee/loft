package com.jeeklee.loft.studio.api;

import com.jeeklee.loft.studio.application.service.StudioDesigns;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class StudioDesignConfig {
    @Bean
    StudioDesigns studioDesigns(@Value("${loft.features.studio-designs:false}") boolean enabled) {
        return new StudioDesigns(enabled);
    }
}
