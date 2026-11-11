package com.jeeklee.loft.studio.api;

import com.jeeklee.loft.studio.application.service.StudioAnnouncements;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
public class StudioAnnouncementConfig {
    @Bean
    StudioAnnouncements studioAnnouncements(@Value("${loft.features.studio-notices:false}") boolean enabled) {
        return new StudioAnnouncements(enabled);
    }
}
