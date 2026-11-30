package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.application.event.StageFact;

public interface StageIntegrationEvents {
    void publishBestEffort(String name, StageFact fact);
}
