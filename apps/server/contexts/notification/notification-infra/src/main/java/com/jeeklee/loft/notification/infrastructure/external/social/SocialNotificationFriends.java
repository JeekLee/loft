package com.jeeklee.loft.notification.infrastructure.external.social;

import com.jeeklee.loft.notification.application.port.NotificationFriends;
import com.jeeklee.loft.social.api.internal.NotificationSocial;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Friends and blocks through social's public query (M22 R17b): no social tables. */
@Component
@RequiredArgsConstructor
class SocialNotificationFriends implements NotificationFriends {
    private final NotificationSocial notificationSocial;

    @Override
    public Set<UUID> friendsOf(UUID user) {
        return new java.util.HashSet<>(notificationSocial.friendsOf(user));
    }

    @Override
    public boolean blockedEitherWay(UUID a, UUID b) {
        return notificationSocial.blockedEitherWay(a, b);
    }

    @Override
    public java.util.Optional<java.time.Instant> friendshipStartedAt(UUID a, UUID b) {
        return notificationSocial.friendshipStartedAt(a, b);
    }
}
