package com.jeeklee.loft.social.application.service;

import static com.jeeklee.loft.social.application.service.MessageFixture.assertCode;
import static com.jeeklee.loft.social.domain.exception.MessageErrorCode.*;
import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.social.application.port.MessageReports;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.conversation.ConversationId;
import com.jeeklee.loft.social.domain.model.message.MessageId;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** Ruling R26: only the receiving participant may report a message; the snapshot goes to moderation untouched. */
class MessageReportServiceTest {
    record Filed(
            UserId reporter,
            MessageReports.Snapshot message,
            MessageReports.Reason reason,
            @Nullable String detail) {}

    final MessageFixture f = new MessageFixture();
    final List<Filed> filed = new ArrayList<>();
    final MessageReports reports = (reporter, message, reason, detail) -> {
        filed.add(new Filed(reporter, message, reason, detail));
        return "report-" + filed.size();
    };
    final MessageReportService service =
            new MessageReportService(new MessageReportTransactions(f.store, f.views, reports));
    final UserId luna = f.user("루나");
    final UserId sol = f.user("솔라");

    @Test
    void theRecipientReportsWithAServerBuiltSnapshot() {
        var sent = f.send(luna, sol, "안녕\n<b>광고</b>");

        String id = service.report(sol, sent.message().id(), "SPAM", " 광고예요 ");

        assertThat(id).isEqualTo("report-1");
        assertThat(filed)
                .containsExactly(new Filed(
                        sol,
                        new MessageReports.Snapshot(
                                new MessageId(sent.message().id()),
                                new ConversationId(sent.conversation().id()),
                                luna,
                                "안녕\n<b>광고</b>",
                                Instant.parse(sent.message().createdAt().toString())),
                        MessageReports.Reason.SPAM,
                        " 광고예요 "));
        // Reporting changes nothing in the conversation: no block, no deletion, nothing read.
        assertThat(f.queries.thread(sol, sent.conversation().id(), null, null).items())
                .hasSize(1);
        assertThat(f.queries.conversations(sol, null, null).unreadConversations())
                .isEqualTo(1);
        assertThat(f.blocks).isEmpty();
    }

    @Test
    void theSenderOutsidersAndUnknownIdsAllGetTheSame404() {
        var sent = f.send(luna, sol, "hi");
        UserId stranger = f.user("남");

        assertCode(() -> service.report(luna, sent.message().id(), "SPAM", null), MESSAGE_NOT_FOUND);
        assertCode(() -> service.report(stranger, sent.message().id(), "SPAM", null), MESSAGE_NOT_FOUND);
        assertCode(() -> service.report(sol, "0190f5a0-0000-7000-8000-000000000001", "SPAM", null), MESSAGE_NOT_FOUND);
        assertThat(filed).isEmpty();
    }

    @Test
    void aMessageOlderThanNinetyDaysIsGone() {
        var sent = f.send(luna, sol, "hi");
        f.clock.advance(Duration.ofDays(90).plusSeconds(1));

        assertCode(() -> service.report(sol, sent.message().id(), "SPAM", null), MESSAGE_NOT_FOUND);
    }

    @Test
    void malformedIdOrReasonIsMsg010() {
        var sent = f.send(luna, sol, "hi");

        assertCode(() -> service.report(sol, "not-a-uuid", "SPAM", null), INVALID_REQUEST);
        assertCode(() -> service.report(sol, null, "SPAM", null), INVALID_REQUEST);
        assertCode(() -> service.report(sol, sent.message().id(), null, null), INVALID_REQUEST);
        assertCode(() -> service.report(sol, sent.message().id(), "RUDE", null), INVALID_REQUEST);
        assertThat(filed).isEmpty();
    }
}
