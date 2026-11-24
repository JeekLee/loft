package com.jeeklee.loft.social.infrastructure.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "social_friendships")
public class SocialFriendshipJpaEntity {
    @EmbeddedId
    private SocialFriendshipJpaKey id;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @SuppressWarnings("NullAway.Init")
    protected SocialFriendshipJpaEntity() {}

    public SocialFriendshipJpaEntity(SocialFriendshipJpaKey id, Instant createdAt) {
        this.id = id;
        this.createdAt = createdAt;
    }

    public SocialFriendshipJpaKey id() {
        return id;
    }

    public Instant createdAt() {
        return createdAt;
    }
}
