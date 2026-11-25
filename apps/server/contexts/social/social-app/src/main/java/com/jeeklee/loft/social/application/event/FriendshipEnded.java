package com.jeeklee.loft.social.application.event;

import com.jeeklee.loft.social.domain.model.common.UserId;

/**
 * The friendship between {@code a} and {@code b} ended (unfriend, or a block in either direction), published inside
 * that social transaction (M22 R19). Consumers treat the pair as unordered.
 */
public record FriendshipEnded(UserId a, UserId b) {
    public java.util.UUID aId() {
        return a.value();
    }

    public java.util.UUID bId() {
        return b.value();
    }
}
