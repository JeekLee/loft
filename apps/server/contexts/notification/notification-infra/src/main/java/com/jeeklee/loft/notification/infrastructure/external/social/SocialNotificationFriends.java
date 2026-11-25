package com.jeeklee.loft.notification.infrastructure.external.social;

import com.jeeklee.loft.notification.application.port.NotificationFriends;
import com.jeeklee.loft.social.application.service.FriendQueries;
import com.jeeklee.loft.social.domain.model.common.UserId;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Friends and blocks through social's public query (M22 R17b): no social tables. */
@Component
@RequiredArgsConstructor
class SocialNotificationFriends implements NotificationFriends {
    private final FriendQueries friendQueries;

    @Override
    public Set<UUID> friendsOf(UUID user) {
        return friendQueries.friendsOf(new UserId(user)).stream()
                .map(UserId::value)
                .collect(Collectors.toSet());
    }

    @Override
    public boolean blockedEitherWay(UUID a, UUID b) {
        return friendQueries.blockedEitherWay(new UserId(a), new UserId(b));
    }
}
