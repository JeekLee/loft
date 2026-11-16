package com.jeeklee.loft.message.application.port;

import com.jeeklee.loft.message.domain.model.UserId;

/** Social's current friendship (through social's public query, never its tables). */
public interface MessageFriendships {
    boolean areFriends(UserId a, UserId b);
}
