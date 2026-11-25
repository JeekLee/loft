package com.jeeklee.loft.notification.application.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Converts adapter inputs before crossing the proxied transaction boundary (ADR-0038). */
@Service
@RequiredArgsConstructor
public class NotificationPreferences {
    private final NotificationPreferencesTransactions notificationPreferencesTransactions;

    public record View(boolean friendPerform) {}

    public View getForCaller(String user) {
        return get(UUID.fromString(user));
    }

    public View updateForCaller(String user, @Nullable Boolean friendPerform) {
        return update(UUID.fromString(user), friendPerform);
    }

    public View get(UUID user) {
        return notificationPreferencesTransactions.get(user);
    }

    public View update(UUID user, @Nullable Boolean friendPerform) {
        return notificationPreferencesTransactions.update(user, friendPerform);
    }
}
