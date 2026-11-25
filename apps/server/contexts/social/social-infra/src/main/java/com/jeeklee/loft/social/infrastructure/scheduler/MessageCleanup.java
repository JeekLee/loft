package com.jeeklee.loft.social.infrastructure.scheduler;

import com.jeeklee.loft.social.application.service.MessageRetention;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Daily 90-day purge (ruling R12), after the notification purge. */
@Component
@RequiredArgsConstructor
class MessageCleanup {
    private final MessageRetention messageRetention;

    @Scheduled(cron = "0 30 4 * * *", zone = "Asia/Seoul")
    public void purge() {
        messageRetention.purge();
    }
}
