package com.jeeklee.loft.social.infrastructure.entity;

import com.jeeklee.loft.social.domain.model.message.MessageKind;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "message")
public class MessageJpaEntity {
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

    public MessageKind kind() {
        return kind;
    }

    @Nullable
    public String gatheringId() {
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

    public String id() {
        return id;
    }

    public String conversationId() {
        return conversationId;
    }

    public UUID senderId() {
        return senderId;
    }

    public String body() {
        return body;
    }

    @Nullable
    public UUID clientId() {
        return clientId;
    }

    public boolean countsTowardQuota() {
        return countsTowardQuota;
    }

    public Instant createdAt() {
        return createdAt;
    }
}
