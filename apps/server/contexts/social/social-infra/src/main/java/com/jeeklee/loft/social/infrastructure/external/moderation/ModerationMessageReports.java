package com.jeeklee.loft.social.infrastructure.external.moderation;

import com.jeeklee.loft.moderation.application.dto.ReportMessageView;
import com.jeeklee.loft.moderation.application.service.ReportService;
import com.jeeklee.loft.social.application.port.MessageReports;
import com.jeeklee.loft.social.domain.model.common.UserId;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** {@link MessageReports} over moderation's report use case (ruling R26; message → moderation, never back). */
@Component
@RequiredArgsConstructor
class ModerationMessageReports implements MessageReports {
    private final ReportService reportService;

    @Override
    public String file(UserId reporter, Snapshot message, Reason reason, @Nullable String detail) {
        return reportService.fileMessageForCaller(
                reporter.toString(),
                message.senderId().toString(),
                new ReportMessageView(
                        message.messageId().value(),
                        message.conversationId().value(),
                        message.body(),
                        message.sentAt()),
                reason.name(),
                detail);
    }
}
