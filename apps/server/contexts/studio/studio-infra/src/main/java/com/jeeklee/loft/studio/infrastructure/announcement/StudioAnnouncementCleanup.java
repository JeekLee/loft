package com.jeeklee.loft.studio.infrastructure.announcement;

import com.jeeklee.loft.studio.application.service.StudioAnnouncementRetention;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class StudioAnnouncementCleanup {
    private final StudioAnnouncementRetention retention;

    StudioAnnouncementCleanup(StudioAnnouncementRetention retention) {
        this.retention = retention;
    }

    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")
    public void purge() {
        retention.purge();
    }
}
