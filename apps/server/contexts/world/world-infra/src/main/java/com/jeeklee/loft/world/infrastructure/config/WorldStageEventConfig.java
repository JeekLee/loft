package com.jeeklee.loft.world.infrastructure.config;

import com.jeeklee.loft.world.application.port.WorldWireDelivery;
import com.jeeklee.loft.world.application.service.WorldStageFacts;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

/** One accepted-stage observer, installed without crossing a BC or introducing a bean cycle. */
@Component
@RequiredArgsConstructor
public class WorldStageEventConfig implements InitializingBean {
    private final WorldWireDelivery worldWireDelivery;
    private final WorldStageFacts worldStageFacts;

    @Override
    public void afterPropertiesSet() {
        worldWireDelivery.onStage(worldStageFacts::changed);
    }
}
