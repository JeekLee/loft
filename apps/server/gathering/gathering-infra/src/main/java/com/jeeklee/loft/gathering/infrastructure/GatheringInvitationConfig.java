package com.jeeklee.loft.gathering.infrastructure;

import com.jeeklee.loft.gathering.application.port.*;
import com.jeeklee.loft.message.application.service.GatheringInvitations;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
public class GatheringInvitationConfig {
    @Bean
    GatheringInvitationRedactor gatheringInvitationRedactor(GatheringInvitations invitations) {
        return invitations::redact;
    }

    @Bean
    GatheringInvitationSender gatheringInvitationSender(GatheringInvitations invitations) {
        return invitations::send;
    }
}
