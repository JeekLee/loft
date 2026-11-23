package com.jeeklee.loft.social.infrastructure.persistence.message;

import com.jeeklee.loft.social.domain.model.message.MessageKind;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "message")
class MessageJpaEntity {
    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "conversation_id", nullable = false, length = 36)
    private String conversationId;

    @Column(name = "sender_id", nullable = false)
    private UUID senderId;

    @Column(nullable = false, length = 2000)
    private String body;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private MessageKind kind;

    @Column(name = "gathering_id", length = 36)
    private @Nullable String gatheringId;

    MessageKind kind() {
        return kind;
    }

    @Nullable
    String gatheringId() {
        return gatheringId;
    }

    @Column(name = "client_id")
    private @Nullable UUID clientId;

    @Column(name = "counts_toward_quota", nullable = false)
    private boolean countsTowardQuota;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @SuppressWarnings("NullAway.Init")
    protected MessageJpaEntity() {}

    String id() {
        return id;
    }

    String conversationId() {
        return conversationId;
    }

    UUID senderId() {
        return senderId;
    }

    String body() {
        return body;
    }

    @Nullable
    UUID clientId() {
        return clientId;
    }

    boolean countsTowardQuota() {
        return countsTowardQuota;
    }

    Instant createdAt() {
        return createdAt;
    }
}
