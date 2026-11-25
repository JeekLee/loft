package com.jeeklee.loft.notification.application.service;

import com.jeeklee.loft.notification.application.dao.NotificationDao;
import com.jeeklee.loft.notification.application.port.NotificationPusher;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NotificationChangesTransactions {
    private final NotificationDao notificationDao;
    private final NotificationViews notificationViews;
    private final NotificationPusher notificationPusher;
    private final Clock clock;

    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public void deliver(UUID user, Collection<String> changed) {
        var cutoff = clock.instant().minus(Duration.ofDays(30));
        notificationPusher.changed(
                user,
                notificationViews.items(notificationDao.findAll(user, changed, cutoff)),
                notificationDao.unreadCount(user, cutoff));
    }
}
