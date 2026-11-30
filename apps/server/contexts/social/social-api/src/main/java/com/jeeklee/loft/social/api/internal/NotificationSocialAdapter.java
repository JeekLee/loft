package com.jeeklee.loft.social.api.internal;

import com.jeeklee.loft.social.application.service.FriendQueries;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class NotificationSocialAdapter implements NotificationSocial {
    private final FriendQueries friendQueries;

    @Override
    public Set<UUID> friendsOf(UUID user) {
        return friendQueries.friendsOfUser(user);
    }

    @Override
    public boolean blockedEitherWay(UUID a, UUID b) {
        return friendQueries.blockedEitherWayUsers(a, b);
    }

    @Override
    public java.util.Optional<java.time.Instant> friendshipStartedAt(UUID a, UUID b) {
        return friendQueries.friendshipStartedAt(a, b);
    }
}
