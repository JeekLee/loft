package com.jeeklee.loft.social.infrastructure.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "conversation")
public class ConversationJpaEntity {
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

    public String id() {
        return id;
    }

    public UUID userLow() {
        return userLow;
    }

    public UUID userHigh() {
        return userHigh;
    }

    public UUID initiator() {
        return initiator;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant lastMessageAt() {
        return lastMessageAt;
    }

    @Nullable
    public String lastMessageId() {
        return lastMessageId;
    }
}
