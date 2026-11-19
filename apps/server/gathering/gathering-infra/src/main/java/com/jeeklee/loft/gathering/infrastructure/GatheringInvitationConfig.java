package com.jeeklee.loft.gathering.infrastructure;

import com.jeeklee.loft.gathering.application.port.GatheringInvitationRedactor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
public class GatheringInvitationConfig {
    @Bean
    @ConditionalOnMissingBean(GatheringInvitationRedactor.class)
    GatheringInvitationRedactor gatheringInvitationRedactor() {
        return id -> {};
    }
}
