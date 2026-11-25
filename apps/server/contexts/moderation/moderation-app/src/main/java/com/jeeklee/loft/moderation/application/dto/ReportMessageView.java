package com.jeeklee.loft.moderation.application.dto;

import com.jeeklee.loft.moderation.domain.model.report.ReportedMessage;
import java.time.Instant;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

public record ReportMessageView(
        @NonNull String messageId,
        @NonNull String conversationId,
        @NonNull String body,
        @NonNull Instant sentAt) {
    public static @Nullable ReportMessageView of(@Nullable ReportedMessage m) {
        return m == null ? null : new ReportMessageView(m.messageId(), m.conversationId(), m.body(), m.sentAt());
    }
}
