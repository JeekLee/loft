package com.jeeklee.loft.social.infrastructure.persistence.message;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "conversation")
class ConversationJpaEntity {
    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "user_low", nullable = false)
    private UUID userLow;

    @Column(name = "user_high", nullable = false)
    private UUID userHigh;

    @Column(name = "initiator_id", nullable = false)
    private UUID initiator;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "last_message_at", nullable = false)
    private Instant lastMessageAt;

    @Column(name = "last_message_id", length = 36)
    private @Nullable String lastMessageId;

    @SuppressWarnings("NullAway.Init")
    protected ConversationJpaEntity() {}

    String id() {
        return id;
    }

    UUID userLow() {
        return userLow;
    }

    UUID userHigh() {
        return userHigh;
    }

    UUID initiator() {
        return initiator;
    }

    Instant createdAt() {
        return createdAt;
    }

    Instant lastMessageAt() {
        return lastMessageAt;
    }

    @Nullable
    String lastMessageId() {
        return lastMessageId;
    }
}
