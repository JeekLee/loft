package com.jeeklee.loft.notification.application.service;

import com.jeeklee.loft.notification.application.dao.NotificationDao;
import com.jeeklee.loft.notification.application.port.NotificationPusher;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.*;
import org.springframework.transaction.support.*;

/** One after-commit delivery per recipient per transaction; rollback discards the entire batch. */
@Component
public class NotificationChanges {
    private static final System.Logger LOG = System.getLogger(NotificationChanges.class.getName());
    private final Object key = new Object();
    private final NotificationDao dao;
    private final NotificationViews views;
    private final NotificationPusher pusher;
    private final Clock clock;
    private final TransactionTemplate read;

    public NotificationChanges(
            NotificationDao dao,
            NotificationViews views,
            NotificationPusher pusher,
            Clock clock,
            PlatformTransactionManager manager) {
        this.dao = dao;
        this.views = views;
        this.pusher = pusher;
        this.clock = clock;
        read = new TransactionTemplate(manager);
        read.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        read.setReadOnly(true);
    }

    public void changed(UUID recipient, Collection<String> ids) {
        if (!TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("notification changes require a transaction");
        @SuppressWarnings("unchecked")
        Map<UUID, Set<String>> existing = (Map<UUID, Set<String>>) TransactionSynchronizationManager.getResource(key);
        Map<UUID, Set<String>> pending;
        if (existing != null) pending = existing;
        else {
            pending = new LinkedHashMap<>();
            TransactionSynchronizationManager.bindResource(key, pending);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void suspend() {
                    TransactionSynchronizationManager.unbindResource(key);
                }

                @Override
                public void resume() {
                    TransactionSynchronizationManager.bindResource(key, pending);
                }

                @Override
                public void afterCommit() {
                    pending.forEach((user, changed) -> {
                        try {
                            read.executeWithoutResult(s -> {
                                var cutoff = clock.instant().minus(Duration.ofDays(30));
                                pusher.changed(
                                        user,
                                        views.items(dao.findAll(user, changed, cutoff)),
                                        dao.unreadCount(user, cutoff));
                            });
                        } catch (RuntimeException e) {
                            LOG.log(
                                    System.Logger.Level.WARNING,
                                    "Notification push failed; REST refetch restores inbox",
                                    e);
                        }
                    });
                }

                @Override
                public void afterCompletion(int status) {
                    TransactionSynchronizationManager.unbindResourceIfPossible(key);
                }
            });
        }
        pending.computeIfAbsent(recipient, k -> new LinkedHashSet<>()).addAll(ids);
    }
}
