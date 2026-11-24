package com.jeeklee.loft.studio.infrastructure.external.social;

import com.jeeklee.loft.social.application.service.*;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.studio.application.port.StudioEventFriends;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
class SocialStudioEventFriends implements StudioEventFriends {
    private final FriendQueries friends;
    private final FriendshipQueries friendships;

    SocialStudioEventFriends(FriendQueries friends, FriendshipQueries friendships) {
        this.friends = friends;
        this.friendships = friendships;
    }

    @Override
    public Set<UUID> friendsOf(UUID user) {
        return friends.friendsOf(new UserId(user)).stream().map(UserId::value).collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public boolean areFriends(UUID a, UUID b) {
        return friendships.areFriends(new UserId(a), new UserId(b));
    }
}
