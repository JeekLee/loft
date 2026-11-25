package com.jeeklee.loft.studio.infrastructure.external.social;

import com.jeeklee.loft.social.application.service.*;
import com.jeeklee.loft.studio.application.port.StudioEventFriends;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class SocialStudioEventFriends implements StudioEventFriends {
    private final FriendQueries friendQueries;
    private final FriendshipQueries friendshipQueries;

    @Override
    public Set<UUID> friendsOf(UUID user) {
        return friendQueries.friendsOfUser(user);
    }

    @Override
    public boolean areFriends(UUID a, UUID b) {
        return friendshipQueries.areFriendsUsers(a, b);
    }
}
