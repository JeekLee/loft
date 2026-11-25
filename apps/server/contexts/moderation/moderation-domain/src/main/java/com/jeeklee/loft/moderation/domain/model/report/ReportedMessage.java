package com.jeeklee.loft.moderation.domain.model.report;

import com.jeeklee.loft.moderation.domain.exception.ModerationErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.Instant;
import lombok.NonNull;

/**
 * A reported 쪽지 as the message BC handed it over (M22 ruling R26): kept with the report, so the evidence survives the
 * message's 90-day purge and the sender's account deletion. The sender is the report's target. Moderation knows
 * nothing else about messages (ruling R2): the ids are opaque strings and the body is stored exactly as sent.
 *
 * @param body the text as sent, 1-{@value #MAX_BODY_CHARS} characters (the column's size, not the message BC's rule)
 */
public record ReportedMessage(
        @NonNull String messageId,
        @NonNull String conversationId,
        @NonNull String body,
        @NonNull Instant sentAt) {

    public static final int MAX_BODY_CHARS = 2000;
    private static final int MAX_ID_CHARS = 36;

    public ReportedMessage {
        if (!opaqueId(messageId)
                || !opaqueId(conversationId)
                || body.isEmpty()
                || body.codePointCount(0, body.length()) > MAX_BODY_CHARS) {
            throw ExceptionCreator.create(ModerationErrorCode.INVALID_REPORT_SUBJECT);
        }
    }

    private static boolean opaqueId(String id) {
        return !id.isBlank() && id.length() <= MAX_ID_CHARS;
    }
}
