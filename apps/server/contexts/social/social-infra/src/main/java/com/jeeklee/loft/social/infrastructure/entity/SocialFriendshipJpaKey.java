package com.jeeklee.loft.social.infrastructure.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.util.*;
import org.jspecify.annotations.Nullable;

@Embeddable
public class SocialFriendshipJpaKey implements Serializable {
    @Column(name = "user_low", nullable = false)
    private UUID userLow;

    @Column(name = "user_high", nullable = false)
    private UUID userHigh;

    @SuppressWarnings("NullAway.Init")
    protected SocialFriendshipJpaKey() {}

    public SocialFriendshipJpaKey(UUID userLow, UUID userHigh) {
        this.userLow = userLow;
        this.userHigh = userHigh;
    }

    public UUID userLow() {
        return userLow;
    }

    public UUID userHigh() {
        return userHigh;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof SocialFriendshipJpaKey that
                && userLow.equals(that.userLow)
                && userHigh.equals(that.userHigh);
    }

    @Override
    public int hashCode() {
        return Objects.hash(userLow, userHigh);
    }
}
