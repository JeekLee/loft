package com.jeeklee.loft.notification.application.service;

import com.jeeklee.loft.notification.application.dto.NotificationItem;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Converts adapter inputs before crossing the proxied transaction boundary (ADR-0038). */
@Service
@RequiredArgsConstructor
public class NotificationService {
    private final NotificationTransactions notificationTransactions;

    public record Page(
            List<NotificationItem> items,
            long unreadCount,
            @Nullable String nextBefore) {}

    public record ReadResult(long unreadCount) {}

    public Page listForCaller(
            String recipient, @Nullable String filter, @Nullable String before, @Nullable String limit) {
        return list(UUID.fromString(recipient), filter, before, limit);
    }

    public ReadResult markReadForCaller(String recipient, @Nullable List<String> ids) {
        return markRead(UUID.fromString(recipient), ids);
    }

    public Page list(UUID recipient, @Nullable String filter, @Nullable String before, @Nullable String limit) {
        return notificationTransactions.list(recipient, filter, before, limit);
    }

    public Page page(UUID recipient, @Nullable String before, int limit) {
        return notificationTransactions.page(recipient, before, limit);
    }

    public ReadResult markRead(UUID recipient, @Nullable List<String> ids) {
        return notificationTransactions.markRead(recipient, ids);
    }
}
