package com.jeeklee.loft.studio.infrastructure.scheduler;

import com.jeeklee.loft.studio.application.service.StudioEventRetention;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;

@Component
class StudioEventCleanup {
    private final StudioEventRetention retention;

    StudioEventCleanup(StudioEventRetention retention) {
        this.retention = retention;
    }

    @Scheduled(cron = "0 45 4 * * *", zone = "Asia/Seoul")
    public void purge() {
        retention.purge();
    }
}
