package com.jeeklee.loft.social.infrastructure.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.util.*;
import org.jspecify.annotations.Nullable;

@Embeddable
public class SocialFriendRequestJpaKey implements Serializable {
    @Column(name = "requester_id", nullable = false)
    private UUID requesterId;

    @Column(name = "addressee_id", nullable = false)
    private UUID addresseeId;

    @SuppressWarnings("NullAway.Init")
    protected SocialFriendRequestJpaKey() {}

    public SocialFriendRequestJpaKey(UUID requesterId, UUID addresseeId) {
        this.requesterId = requesterId;
        this.addresseeId = addresseeId;
    }

    public UUID requesterId() {
        return requesterId;
    }

    public UUID addresseeId() {
        return addresseeId;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof SocialFriendRequestJpaKey that
                && requesterId.equals(that.requesterId)
                && addresseeId.equals(that.addresseeId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(requesterId, addresseeId);
    }
}
