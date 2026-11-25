package com.jeeklee.loft.studio.infrastructure.scheduler;

import com.jeeklee.loft.studio.application.service.StudioEventRetention;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class StudioEventCleanup {
    private final StudioEventRetention studioEventRetention;

    @Scheduled(cron = "0 45 4 * * *", zone = "Asia/Seoul")
    public void purge() {
        studioEventRetention.purge();
    }
}
