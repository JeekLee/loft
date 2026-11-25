package com.jeeklee.loft.notification.application.service;

import com.jeeklee.loft.notification.application.repository.NotificationPreferenceRepository;
import com.jeeklee.loft.notification.domain.exception.NotificationErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** My notification settings (M22 R20b): friend studio perform alerts, on unless switched off. */
@Service
@RequiredArgsConstructor
public class NotificationPreferences {

    @Transactional(readOnly = true)
    public View getForCaller(String user) {
        return get(UUID.fromString(user));
    }

    @Transactional
    public View updateForCaller(String user, @Nullable Boolean friendPerform) {
        return update(UUID.fromString(user), friendPerform);
    }

    private final NotificationPreferenceRepository notificationPreferenceRepository;
    private final Clock clock;

    public record View(boolean friendPerform) {}

    @Transactional(readOnly = true)
    public View get(UUID user) {
        return new View(notificationPreferenceRepository.friendPerform(user));
    }

    @Transactional
    public View update(UUID user, @Nullable Boolean friendPerform) {
        if (friendPerform == null) throw ExceptionCreator.create(NotificationErrorCode.INVALID_PREFERENCES);
        notificationPreferenceRepository.setFriendPerform(user, friendPerform, clock.instant());
        return new View(friendPerform);
    }
}
