package com.jeeklee.loft.message.application.port;

import com.jeeklee.loft.message.domain.model.common.UserId;
import com.jeeklee.loft.message.domain.model.conversation.ConversationId;
import com.jeeklee.loft.message.domain.model.message.MessageId;
import java.time.Instant;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Files a report about a received message with moderation (ruling R26). Moderation does not know the message BC
 * (ruling R2): this BC checks who may report and hands over a snapshot; the report survives the message.
 */
public interface MessageReports {

    /** Why (moderation's reasons, by name). */
    enum Reason {
        HARASSMENT,
        SEXUAL,
        SPAM,
        OTHER
    }

    /** The message as it is now; the sender is the reported person. */
    record Snapshot(MessageId messageId, ConversationId conversationId, UserId senderId, String body, Instant sentAt) {
        public Snapshot {
            Objects.requireNonNull(messageId);
            Objects.requireNonNull(conversationId);
            Objects.requireNonNull(senderId);
            Objects.requireNonNull(body);
            Objects.requireNonNull(sentAt);
        }
    }

    /**
     * Files it in the caller's transaction and returns the new report's id. Moderation's own refusals (detail rules,
     * the sender's account gone) propagate as its {@code MOD-} errors.
     */
    String file(UserId reporter, Snapshot message, Reason reason, @Nullable String detail);
}
