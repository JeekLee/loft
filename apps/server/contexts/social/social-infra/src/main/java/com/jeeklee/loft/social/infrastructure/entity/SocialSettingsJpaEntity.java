package com.jeeklee.loft.social.infrastructure.entity;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "social_settings")
public class SocialSettingsJpaEntity {
    @Id
    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "accepts_requests", nullable = false)
    private boolean acceptsRequests;

    @SuppressWarnings("NullAway.Init")
    protected SocialSettingsJpaEntity() {}

    public SocialSettingsJpaEntity(UUID userId, boolean acceptsRequests) {
        this.userId = userId;
        this.acceptsRequests = acceptsRequests;
    }

    public UUID userId() {
        return userId;
    }

    public boolean acceptsRequests() {
        return acceptsRequests;
    }
}
