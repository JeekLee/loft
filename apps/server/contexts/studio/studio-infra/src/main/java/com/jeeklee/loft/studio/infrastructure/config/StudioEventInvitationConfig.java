package com.jeeklee.loft.studio.infrastructure.config;

import com.jeeklee.loft.social.application.service.StudioEventInvitations;
import com.jeeklee.loft.studio.application.port.*;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
public class StudioEventInvitationConfig {
    @Bean
    StudioEventInvitationRedactor studioEventInvitationRedactor(StudioEventInvitations invitations) {
        return invitations::redact;
    }

    @Bean
    StudioEventInvitationSender studioEventInvitationSender(StudioEventInvitations invitations) {
        return invitations::send;
    }
}
