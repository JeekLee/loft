package com.jeeklee.loft.studio.infrastructure.external.social;

import com.jeeklee.loft.social.application.service.*;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.studio.application.port.StudioEventFriends;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class SocialStudioEventFriends implements StudioEventFriends {
    private final FriendQueries friendQueries;
    private final FriendshipQueries friendshipQueries;

    @Override
    public Set<UUID> friendsOf(UUID user) {
        return friendQueries.friendsOf(new UserId(user)).stream()
                .map(UserId::value)
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public boolean areFriends(UUID a, UUID b) {
        return friendshipQueries.areFriends(new UserId(a), new UserId(b));
    }
}
