package com.jeeklee.loft.notification.infrastructure.retention;

import com.jeeklee.loft.notification.application.service.NotificationRetention;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class NotificationCleanup {
    private final NotificationRetention retention;

    NotificationCleanup(NotificationRetention retention) {
        this.retention = retention;
    }

    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")
    public void purge() {
        retention.purge();
    }
}
