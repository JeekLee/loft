package com.jeeklee.loft.message.infrastructure.retention;

import com.jeeklee.loft.message.application.service.MessageRetention;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Daily 90-day purge (ruling R12), after the notification purge. */
@Component
class MessageCleanup {
    private final MessageRetention retention;

    MessageCleanup(MessageRetention retention) {
        this.retention = retention;
    }

    @Scheduled(cron = "0 30 4 * * *", zone = "Asia/Seoul")
    public void purge() {
        retention.purge();
    }
}
