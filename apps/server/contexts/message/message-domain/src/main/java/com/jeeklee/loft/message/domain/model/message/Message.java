package com.jeeklee.loft.message.domain.model.message;

import com.jeeklee.loft.message.domain.model.common.UserId;
import com.jeeklee.loft.message.domain.model.conversation.ConversationId;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One message. {@code countsTowardQuota} is fixed at send time (ruling R8): the recipient was not the sender's friend
 * and had never sent in the conversation. Gathering invitations never count.
 */
@CheckReturnValue
public record Message(
        MessageId id,
        ConversationId conversationId,
        UserId senderId,
        MessageBody body,
        @Nullable UUID clientId,
        boolean countsTowardQuota,
        Instant createdAt,
        MessageKind kind,
        @Nullable String gatheringId) {
    /** Existing callers create ordinary text. */
    public Message(
            MessageId id,
            ConversationId conversationId,
            UserId senderId,
            MessageBody body,
            @Nullable UUID clientId,
            boolean countsTowardQuota,
            Instant createdAt) {
        this(id, conversationId, senderId, body, clientId, countsTowardQuota, createdAt, MessageKind.TEXT, null);
    }

    public static final String INVITATION_PREVIEW = "이벤트 초대";

    /** Titles arrive already normalized by their owning BC; retain them exactly, including Unicode format marks. */
    public static boolean validInvitationTitle(String title) {
        int length = title.codePointCount(0, title.length());
        return length >= 1
                && length <= 40
                && title.codePoints()
                        .noneMatch(cp -> Character.isISOControl(cp)
                                || Character.getType(cp) == Character.LINE_SEPARATOR
                                || Character.getType(cp) == Character.PARAGRAPH_SEPARATOR);
    }

    public String preview() {
        return kind == MessageKind.TEXT
                ? body.preview()
                : INVITATION_PREVIEW + (body.value().isEmpty() ? "" : ": " + body.value());
    }

    public Message {
        Objects.requireNonNull(id);
        Objects.requireNonNull(conversationId);
        Objects.requireNonNull(senderId);
        Objects.requireNonNull(body);
        Objects.requireNonNull(createdAt);
        Objects.requireNonNull(kind);
        if ((kind == MessageKind.GATHERING_INVITE) != (gatheringId != null))
            throw new IllegalArgumentException("gathering id iff invitation");
        if (kind == MessageKind.GATHERING_INVITE
                && (Objects.requireNonNull(gatheringId).isBlank()
                        || countsTowardQuota
                        || (!body.value().isEmpty() && !validInvitationTitle(body.value()))))
            throw new IllegalArgumentException("invalid invitation");
    }
}
