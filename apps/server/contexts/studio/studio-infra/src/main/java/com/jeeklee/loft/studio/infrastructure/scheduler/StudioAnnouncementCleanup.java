package com.jeeklee.loft.studio.infrastructure.scheduler;

import com.jeeklee.loft.studio.application.service.StudioAnnouncementRetention;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class StudioAnnouncementCleanup {
    private final StudioAnnouncementRetention studioAnnouncementRetention;

    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")
    public void purge() {
        studioAnnouncementRetention.purge();
    }
}
