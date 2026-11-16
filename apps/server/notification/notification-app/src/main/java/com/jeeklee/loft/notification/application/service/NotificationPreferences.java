package com.jeeklee.loft.notification.application.service;

import com.jeeklee.loft.notification.application.repository.NotificationPreferenceRepository;
import com.jeeklee.loft.notification.domain.exception.NotificationErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.Clock;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** My notification settings (M22 R20b): friend studio perform alerts, on unless switched off. */
@Service
public class NotificationPreferences {
    private final NotificationPreferenceRepository repository;
    private final Clock clock;

    public NotificationPreferences(NotificationPreferenceRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public record View(boolean friendPerform) {}

    @Transactional(readOnly = true)
    public View get(UUID user) {
        return new View(repository.friendPerform(user));
    }

    @Transactional
    public View update(UUID user, @Nullable Boolean friendPerform) {
        if (friendPerform == null) throw ExceptionCreator.create(NotificationErrorCode.INVALID_PREFERENCES);
        repository.setFriendPerform(user, friendPerform, clock.instant());
        return new View(friendPerform);
    }
}
