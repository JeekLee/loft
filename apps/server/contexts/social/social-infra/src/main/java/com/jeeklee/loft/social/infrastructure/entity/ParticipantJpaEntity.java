package com.jeeklee.loft.social.infrastructure.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "conversation_participant")
@IdClass(ParticipantJpaEntity.Key.class)
public class ParticipantJpaEntity {
    /** Composite key ({@code @IdClass}): field names match the {@code @Id} attributes. */
    static class Key implements Serializable {
        private static final long serialVersionUID = 1L;
        private @Nullable String conversationId;
        private @Nullable UUID userId;

        protected Key() {}

        @Override
        public boolean equals(@Nullable Object o) {
            return o instanceof Key k
                    && java.util.Objects.equals(conversationId, k.conversationId)
                    && java.util.Objects.equals(userId, k.userId);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(conversationId, userId);
        }
    }

    @Id
    @Column(name = "conversation_id", length = 36)
    private String conversationId;

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "last_read_message_id", length = 36)
    private @Nullable String lastReadMessageId;

    @Column(name = "unread_count", nullable = false)
    private int unreadCount;

    @Column(name = "has_sent", nullable = false)
    private boolean hasSent;

    @Column(name = "counterpart_deleted", nullable = false)
    private boolean counterpartDeleted;

    @SuppressWarnings("NullAway.Init")
    protected ParticipantJpaEntity() {}

    public String conversationId() {
        return conversationId;
    }

    public UUID userId() {
        return userId;
    }

    @Nullable
    public String lastReadMessageId() {
        return lastReadMessageId;
    }

    public int unreadCount() {
        return unreadCount;
    }

    public boolean hasSent() {
        return hasSent;
    }

    public boolean counterpartDeleted() {
        return counterpartDeleted;
    }
}
