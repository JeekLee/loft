package com.jeeklee.loft.notification.infrastructure.scheduler;

import com.jeeklee.loft.notification.application.service.NotificationRetention;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class NotificationCleanup {
    private final NotificationRetention notificationRetention;

    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")
    public void purge() {
        notificationRetention.purge();
    }
}
