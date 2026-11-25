package com.jeeklee.loft.social.infrastructure.external.moderation;

import com.jeeklee.loft.moderation.application.service.ReportService;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import com.jeeklee.loft.moderation.domain.model.report.ReportReason;
import com.jeeklee.loft.moderation.domain.model.report.ReportedMessage;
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
        return reportService
                .fileMessage(
                        new MemberId(reporter.toString()),
                        new MemberId(message.senderId().toString()),
                        new ReportedMessage(
                                message.messageId().value(),
                                message.conversationId().value(),
                                message.body(),
                                message.sentAt()),
                        ReportReason.valueOf(reason.name()),
                        detail)
                .value();
    }
}
