package com.jeeklee.loft.shared.support.realtime;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class RealtimeConnectionBeans {
    @Bean(destroyMethod = "")
    RealtimeConnections.CloseThreads realtimeCloseThreads() {
        return new RealtimeConnections.CloseThreads(RealtimeConnections.newCloseExecutor());
    }

    @Bean
    @ConditionalOnMissingBean(RealtimeSendOverflow.class)
    RealtimeSendOverflow realtimeSendOverflow() {
        return RealtimeSendOverflow.CLOSE;
    }

    @Bean
    RealtimeConnections.SendLimits realtimeSendLimits(RealtimeProperties properties) {
        return RealtimeConnections.SendLimits.from(properties);
    }
}
