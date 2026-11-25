package com.jeeklee.loft.moderation.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.moderation.domain.exception.ModerationErrorCode;
import com.jeeklee.loft.moderation.domain.model.report.ContextPosition;
import com.jeeklee.loft.moderation.domain.model.report.Report;
import com.jeeklee.loft.moderation.domain.model.report.ReportContext;
import com.jeeklee.loft.moderation.domain.model.report.ReportId;
import com.jeeklee.loft.moderation.domain.model.report.ReportReason;
import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.ErrorCode;
import java.time.Instant;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class ReportTest {
    static final com.jeeklee.loft.moderation.domain.model.common.MemberId ALICE =
            new com.jeeklee.loft.moderation.domain.model.common.MemberId("0190f5a0-0000-7000-8000-000000000001");
    static final com.jeeklee.loft.moderation.domain.model.common.MemberId BOB =
            new com.jeeklee.loft.moderation.domain.model.common.MemberId("0190f5a0-0000-7000-8000-000000000002");
    static final Instant NOW = Instant.parse("2026-11-05T10:00:00Z");

    static final ReportId ID = new ReportId("0190f5a0-0000-7000-8000-0000000000ff");
    static final ReportContext CONTEXT = ReportContext.snapshot("밥#0001", NOW);

    @Test
    void filesAReportWithItsContext() {
        Report report = file(ReportReason.HARASSMENT, "  계속 따라다녀요  ");

        assertThat(report.id()).isEqualTo(ID);
        assertThat(report.reporter()).isEqualTo(ALICE);
        assertThat(report.target()).isEqualTo(BOB);
        assertThat(report.reason()).isEqualTo(ReportReason.HARASSMENT);
        assertThat(report.detailText()).contains("계속 따라다녀요");
        assertThat(report.context()).isEqualTo(CONTEXT);
        assertThat(report.createdAt()).isEqualTo(NOW);
    }

    @Test
    void detailIsOptionalExceptForOther() {
        assertThat(file(ReportReason.SPAM, null).detailText()).isEmpty();
        assertThat(file(ReportReason.SEXUAL, "   ").detailText()).isEmpty();
        assertThat(file(ReportReason.OTHER, "설명").detailText()).contains("설명");
        assertCode(() -> file(ReportReason.OTHER, null), ModerationErrorCode.REPORT_DETAIL_REQUIRED);
        assertCode(() -> file(ReportReason.OTHER, " \n "), ModerationErrorCode.REPORT_DETAIL_REQUIRED);
    }

    @Test
    void detailIsAtMost500CodePoints() {
        String emoji500 = "😀".repeat(500); // 1000 UTF-16 units, 500 code points
        assertThat(file(ReportReason.OTHER, emoji500).detailText()).contains(emoji500);
        assertCode(() -> file(ReportReason.OTHER, "가".repeat(501)), ModerationErrorCode.REPORT_DETAIL_TOO_LONG);
    }

    @Test
    void selfReportIsRefused() {
        assertCode(
                () -> Report.file(ID, ALICE, ALICE, ReportReason.SPAM, null, CONTEXT, NOW),
                ModerationErrorCode.CANNOT_REPORT_SELF);
    }

    @Test
    void contextCanCarryTheWorldLocation() {
        ReportContext located = CONTEXT.withLocation("2", new ContextPosition(10, 20), new ContextPosition(30.5, 40));

        assertThat(located.targetNickname()).isEqualTo("밥#0001");
        assertThat(located.capturedAt()).isEqualTo(NOW);
        assertThat(located.floorId()).isEqualTo("2");
        assertThat(located.reporterPosition()).isEqualTo(new ContextPosition(10, 20));
        assertThat(located.targetPosition()).isEqualTo(new ContextPosition(30.5, 40));
        assertThat(CONTEXT.floorId()).isNull();
    }

    private static Report file(ReportReason reason, @Nullable String detail) {
        return Report.file(ID, ALICE, BOB, reason, detail, CONTEXT, NOW);
    }

    private static void assertCode(Supplier<?> call, ErrorCode code) {
        assertThatThrownBy(call::get)
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(code);
    }
}
