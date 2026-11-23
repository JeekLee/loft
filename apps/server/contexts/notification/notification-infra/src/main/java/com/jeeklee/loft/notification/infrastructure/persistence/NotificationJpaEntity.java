package com.jeeklee.loft.notification.infrastructure.persistence;

import com.jeeklee.loft.notification.domain.model.notification.NotificationKind;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "notification")
class NotificationJpaEntity {
    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "recipient_id", nullable = false)
    private UUID recipient;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private NotificationKind kind;

    @Column(name = "actor_id")
    private @Nullable UUID actor;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private String payload;

    @Column(name = "dedupe_key", nullable = false, unique = true, length = 255)
    private String dedupeKey;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "read_at")
    private @Nullable Instant readAt;

    @SuppressWarnings("NullAway.Init")
    protected NotificationJpaEntity() {}

    String id() {
        return id;
    }

    UUID recipient() {
        return recipient;
    }

    NotificationKind kind() {
        return kind;
    }

    @Nullable
    UUID actor() {
        return actor;
    }

    String payload() {
        return payload;
    }

    String dedupeKey() {
        return dedupeKey;
    }

    Instant createdAt() {
        return createdAt;
    }

    @Nullable
    Instant readAt() {
        return readAt;
    }
}
