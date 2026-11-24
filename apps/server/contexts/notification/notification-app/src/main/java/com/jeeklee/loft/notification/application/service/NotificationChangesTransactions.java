package com.jeeklee.loft.notification.application.service;

import com.jeeklee.loft.notification.application.dao.NotificationDao;
import com.jeeklee.loft.notification.application.port.NotificationPusher;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationChangesTransactions {
    private final NotificationDao dao;
    private final NotificationViews views;
    private final NotificationPusher pusher;
    private final Clock clock;

    public NotificationChangesTransactions(
            NotificationDao dao, NotificationViews views, NotificationPusher pusher, Clock clock) {
        this.dao = dao;
        this.views = views;
        this.pusher = pusher;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public void deliver(UUID user, Collection<String> changed) {
        var cutoff = clock.instant().minus(Duration.ofDays(30));
        pusher.changed(user, views.items(dao.findAll(user, changed, cutoff)), dao.unreadCount(user, cutoff));
    }
}
