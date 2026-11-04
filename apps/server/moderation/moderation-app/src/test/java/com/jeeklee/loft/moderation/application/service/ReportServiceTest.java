package com.jeeklee.loft.moderation.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.moderation.application.port.ReportContextSource;
import com.jeeklee.loft.moderation.application.support.FakeMembers;
import com.jeeklee.loft.moderation.application.support.InMemoryModeration;
import com.jeeklee.loft.moderation.application.support.MutableClock;
import com.jeeklee.loft.moderation.domain.exception.ModerationErrorCode;
import com.jeeklee.loft.moderation.domain.model.MemberId;
import com.jeeklee.loft.moderation.domain.model.Report;
import com.jeeklee.loft.moderation.domain.model.ReportContext;
import com.jeeklee.loft.moderation.domain.model.ReportId;
import com.jeeklee.loft.moderation.domain.model.ReportReason;
import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.ErrorCode;
import java.time.Instant;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class ReportServiceTest {

    private final InMemoryModeration store = new InMemoryModeration();
    private final FakeMembers members = new FakeMembers();
    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-05T10:00:00Z"));
    private final ReportContextSource contexts = (reporter, target) ->
            ReportContext.snapshot(target.nicknameIfSet().map(n -> n.display()).orElse(null), clock.instant());
    private final ReportService service =
            new ReportService(store, members, contexts, new ReportIdGenerator(clock), clock);

    private final MemberId alice = members.add("앨리스", "0001");
    private final MemberId bob = members.add("밥", "0002");

    @Test
    void storesTheReportWithItsServerSideContext() {
        ReportId id = service.file(alice, bob, ReportReason.SPAM, " 광고 ");

        assertThat(store.reports())
                .containsExactly(new Report(
                        id,
                        alice,
                        bob,
                        ReportReason.SPAM,
                        java.util.Optional.of("광고"),
                        ReportContext.snapshot("밥#0002", clock.instant()),
                        clock.instant()));
    }

    @Test
    void refusesSelfUnknownAndBadDetails() {
        assertCode(() -> service.file(alice, alice, ReportReason.SPAM, null), ModerationErrorCode.CANNOT_REPORT_SELF);
        assertCode(
                () -> service.file(alice, MemberId.of(UUID.randomUUID()), ReportReason.SPAM, null),
                ModerationErrorCode.USER_NOT_FOUND);
        assertCode(() -> service.file(alice, bob, ReportReason.OTHER, ""), ModerationErrorCode.REPORT_DETAIL_REQUIRED);
        assertCode(
                () -> service.file(alice, bob, ReportReason.HARASSMENT, "가".repeat(501)),
                ModerationErrorCode.REPORT_DETAIL_TOO_LONG);
        assertThat(store.reports()).isEmpty();
    }

    @Test
    void idsAreVersion7AndTimeOrdered() {
        ReportId first = new ReportIdGenerator(clock).next();
        clock.advance(java.time.Duration.ofMillis(1));
        ReportId second = new ReportIdGenerator(clock).next();

        assertThat(first.uuid().version()).isEqualTo(7);
        assertThat(first.uuid().variant()).isEqualTo(2);
        assertThat(first.uuid().getMostSignificantBits() >>> 16)
                .isEqualTo(Instant.parse("2026-11-05T10:00:00Z").toEpochMilli());
        assertThat(first.value().compareTo(second.value())).isNegative();
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(code);
    }
}
