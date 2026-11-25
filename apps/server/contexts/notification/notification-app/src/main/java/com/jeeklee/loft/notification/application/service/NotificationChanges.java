package com.jeeklee.loft.notification.application.service;

import java.util.*;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.*;

/** One after-commit delivery per recipient per transaction; rollback discards the entire batch. */
@Service
@RequiredArgsConstructor
public class NotificationChanges {
    private static final System.Logger LOG = System.getLogger(NotificationChanges.class.getName());
    private final Object object = new Object();
    // Bounded stripes avoid retaining a lock for every recipient ever seen. ReentrantLock does not pin virtual threads.
    private final List<ReentrantLock> reentrantLocks =
            IntStream.range(0, 256).mapToObj(ignored -> new ReentrantLock()).toList();
    private final NotificationChangesTransactions notificationChangesTransactions;

    public void changed(UUID recipient, Collection<String> ids) {
        if (!TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("notification changes require a transaction");
        @SuppressWarnings("unchecked")
        Map<UUID, Set<String>> existing =
                (Map<UUID, Set<String>>) TransactionSynchronizationManager.getResource(object);
        Map<UUID, Set<String>> pending;
        if (existing != null) pending = existing;
        else {
            pending = new LinkedHashMap<>();
            TransactionSynchronizationManager.bindResource(object, pending);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void suspend() {
                    TransactionSynchronizationManager.unbindResource(object);
                }

                @Override
                public void resume() {
                    TransactionSynchronizationManager.bindResource(object, pending);
                }

                @Override
                public void afterCommit() {
                    pending.forEach((user, changed) -> {
                        // Acquire only after the producer commit, before any projection/count reads.
                        // Enqueue under the same lock so an older snapshot cannot follow a newer delivery.
                        var deliveryLock = reentrantLocks.get(Math.floorMod(user.hashCode(), reentrantLocks.size()));
                        deliveryLock.lock();
                        try {
                            notificationChangesTransactions.deliver(user, changed);
                        } catch (RuntimeException e) {
                            LOG.log(
                                    System.Logger.Level.WARNING,
                                    "Notification push failed; REST refetch restores inbox",
                                    e);
                        } finally {
                            deliveryLock.unlock();
                        }
                    });
                }

                @Override
                public void afterCompletion(int status) {
                    TransactionSynchronizationManager.unbindResourceIfPossible(object);
                }
            });
        }
        pending.computeIfAbsent(recipient, k -> new LinkedHashSet<>()).addAll(ids);
    }
}
