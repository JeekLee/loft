package com.jeeklee.loft.notification.infrastructure.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "notification_preference")
public class NotificationPreferenceJpaEntity {
    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "friend_perform", nullable = false)
    private boolean friendPerform;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @SuppressWarnings("NullAway.Init")
    protected NotificationPreferenceJpaEntity() {}

    public NotificationPreferenceJpaEntity(UUID userId, boolean friendPerform, Instant updatedAt) {
        this.userId = userId;
        this.friendPerform = friendPerform;
        this.updatedAt = updatedAt;
    }

    public boolean friendPerform() {
        return friendPerform;
    }
}
