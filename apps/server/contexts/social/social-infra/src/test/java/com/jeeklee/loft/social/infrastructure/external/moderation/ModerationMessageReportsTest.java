package com.jeeklee.loft.social.infrastructure.external.moderation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jeeklee.loft.moderation.application.dto.ReportMessageView;
import com.jeeklee.loft.moderation.application.service.ReportService;
import com.jeeklee.loft.social.application.port.MessageReports;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.conversation.ConversationId;
import com.jeeklee.loft.social.domain.model.message.MessageId;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ModerationMessageReportsTest {
    private final ReportService service = mock(ReportService.class);
    private final ModerationMessageReports adapter = new ModerationMessageReports(service);

    @Test
    void handsModerationTheSnapshotWithTheSenderAsTarget() {
        UserId reporter = new UserId(UUID.randomUUID());
        UserId sender = new UserId(UUID.randomUUID());
        Instant sent = Instant.parse("2026-11-16T09:00:00Z");
        when(service.fileMessageForCaller(any(), any(), any(), any(), any()))
                .thenReturn("0190f5a0-0000-7000-8000-0000000000ff");

        String id = adapter.file(
                reporter,
                new MessageReports.Snapshot(
                        new MessageId("0190f5a0-0000-7000-8000-000000000001"),
                        new ConversationId("0190f5a0-0000-7000-8000-000000000002"),
                        sender,
                        "본문",
                        sent),
                MessageReports.Reason.OTHER,
                "설명");

        assertThat(id).isEqualTo("0190f5a0-0000-7000-8000-0000000000ff");
        verify(service)
                .fileMessageForCaller(
                        reporter.toString(),
                        sender.toString(),
                        new ReportMessageView(
                                "0190f5a0-0000-7000-8000-000000000001",
                                "0190f5a0-0000-7000-8000-000000000002",
                                "본문",
                                sent),
                        "OTHER",
                        "설명");
    }
}
