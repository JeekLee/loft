package com.jeeklee.loft.moderation.api.response;

import com.jeeklee.loft.moderation.application.dto.ReportMessageView;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** The reported 쪽지 as filed (M22 ruling R26). The sender is the report's target. Plain text: render, never parse. */
@Schema(name = "AdminReportMessage")
public record ReportMessageResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String messageId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String conversationId,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The text exactly as sent (plain text)")
        String body,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "date-time")
        Instant sentAt) {

    public static ReportMessageResponse of(ReportMessageView message) {
        return new ReportMessageResponse(
                message.messageId(), message.conversationId(), message.body(), message.sentAt());
    }
}
