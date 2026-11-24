package com.jeeklee.loft.notification.application.service;

import com.jeeklee.loft.notification.application.repository.NotificationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationRetentionTransactions {
    private final NotificationRepository notifications;

    public NotificationRetentionTransactions(NotificationRepository notifications) {
        this.notifications = notifications;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int purgeBatch(java.time.Instant cutoff, int limit) {
        return notifications.purgeBefore(cutoff, limit);
    }
}
