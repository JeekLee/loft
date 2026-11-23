package com.jeeklee.loft.message.infrastructure.social;

import com.jeeklee.loft.message.application.port.MessageFriendships;
import com.jeeklee.loft.message.domain.model.common.UserId;
import com.jeeklee.loft.social.application.service.FriendshipQueries;
import org.springframework.stereotype.Component;

@Component
class SocialMessageFriendships implements MessageFriendships {
    private final FriendshipQueries friendships;

    SocialMessageFriendships(FriendshipQueries friendships) {
        this.friendships = friendships;
    }

    @Override
    public boolean areFriends(UserId a, UserId b) {
        return friendships.areFriends(
                new com.jeeklee.loft.social.domain.model.common.UserId(a.value()),
                new com.jeeklee.loft.social.domain.model.common.UserId(b.value()));
    }
}
