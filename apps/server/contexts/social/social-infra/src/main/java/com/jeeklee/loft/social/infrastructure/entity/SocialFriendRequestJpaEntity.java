package com.jeeklee.loft.social.infrastructure.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "social_friend_requests")
public class SocialFriendRequestJpaEntity {
    @EmbeddedId
    private SocialFriendRequestJpaKey id;

    @Column(name = "status", nullable = false, columnDefinition = "text")
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @SuppressWarnings("NullAway.Init")
    protected SocialFriendRequestJpaEntity() {}

    public SocialFriendRequestJpaEntity(SocialFriendRequestJpaKey id, String status, Instant createdAt) {
        this.id = id;
        this.status = status;
        this.createdAt = createdAt;
    }

    public SocialFriendRequestJpaKey id() {
        return id;
    }

    public String status() {
        return status;
    }

    public Instant createdAt() {
        return createdAt;
    }
}
