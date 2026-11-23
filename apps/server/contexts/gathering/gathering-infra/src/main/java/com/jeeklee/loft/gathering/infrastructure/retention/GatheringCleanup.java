package com.jeeklee.loft.gathering.infrastructure.retention;

import com.jeeklee.loft.gathering.application.service.GatheringRetention;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;

@Component
class GatheringCleanup {
    private final GatheringRetention retention;

    GatheringCleanup(GatheringRetention retention) {
        this.retention = retention;
    }

    @Scheduled(cron = "0 45 4 * * *", zone = "Asia/Seoul")
    public void purge() {
        retention.purge();
    }
}
