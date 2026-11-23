package com.jeeklee.loft.gathering.domain.model;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.gathering.domain.exception.GatheringErrorCode;
import com.jeeklee.loft.gathering.domain.model.gathering.CancelReason;
import com.jeeklee.loft.gathering.domain.model.gathering.GatheringDescription;
import com.jeeklee.loft.gathering.domain.model.gathering.GatheringId;
import com.jeeklee.loft.gathering.domain.model.gathering.GatheringKind;
import com.jeeklee.loft.gathering.domain.model.gathering.GatheringSchedule;
import com.jeeklee.loft.gathering.domain.model.gathering.GatheringState;
import com.jeeklee.loft.gathering.domain.model.gathering.GatheringTitle;
import com.jeeklee.loft.gathering.domain.model.gathering.StudioGathering;
import com.jeeklee.loft.gathering.domain.model.gathering.StudioVenue;
import com.jeeklee.loft.shared.exception.AbstractException;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class StudioGatheringTest {
    static final Instant START = Instant.parse("2026-11-19T13:00:00Z");

    StudioGathering gathering() {
        return StudioGathering.create(
                new GatheringId("019aa6d1-0000-7000-8000-000000000001"),
                new StudioVenue("public-1"),
                null,
                UUID.randomUUID(),
                GatheringKind.PERFORMANCE,
                " 공연 ",
                " 내용 ",
                new GatheringSchedule(START, START.plusSeconds(3600), null),
                false,
                UUID.randomUUID(),
                START.minusSeconds(60));
    }

    void error(java.util.concurrent.Callable<?> action, GatheringErrorCode code) {
        assertThatThrownBy(() -> {
                    var unused = action.call();
                })
                .isInstanceOfSatisfying(
                        AbstractException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    @Test
    void derivesAllStatesAtExactBoundaries() {
        var g = gathering();
        assertThat(g.state(START.minusNanos(1))).isEqualTo(GatheringState.SCHEDULED);
        assertThat(g.state(START)).isEqualTo(GatheringState.LIVE);
        assertThat(g.state(START.plusSeconds(3599))).isEqualTo(GatheringState.LIVE);
        assertThat(g.state(START.plusSeconds(3600))).isEqualTo(GatheringState.ENDED);
        assertThat(g.cancel(CancelReason.OWNER, 0, START.minusSeconds(1)).state(START))
                .isEqualTo(GatheringState.CANCELLED);
    }

    @Test
    void editsScheduledAndPreservesImmutableFields() {
        var g = gathering();
        var next = g.edit(
                GatheringKind.JAM,
                "새 제목",
                "",
                new GatheringSchedule(START.plusSeconds(120), START.plusSeconds(7200), null),
                0,
                START.minusSeconds(30));
        assertThat(next.version()).isEqualTo(1);
        assertThat(next.createdAt()).isEqualTo(g.createdAt());
        assertThat(next.title().value()).isEqualTo("새 제목");
    }

    @Test
    void liveCanChangeEndButNeverStart() {
        var g = gathering();
        assertThat(g.edit(
                                GatheringKind.JAM,
                                "x",
                                "",
                                new GatheringSchedule(START, START.plusSeconds(7200), null),
                                0,
                                START.plusSeconds(30))
                        .schedule()
                        .endsAt())
                .isEqualTo(START.plusSeconds(7200));
        error(
                () -> g.edit(
                        GatheringKind.JAM,
                        "x",
                        "",
                        new GatheringSchedule(START.plusSeconds(60), START.plusSeconds(7200), null),
                        0,
                        START),
                GatheringErrorCode.START_FIXED);
        error(
                () -> g.edit(GatheringKind.JAM, "x", "", g.schedule(), 0, START.plusSeconds(3600)),
                GatheringErrorCode.WRONG_STATE);
        error(
                () -> g.edit(
                        GatheringKind.JAM,
                        "x",
                        "",
                        new GatheringSchedule(START, START.plusSeconds(1800), null),
                        0,
                        START.plusSeconds(1800)),
                GatheringErrorCode.END_PAST);
    }

    @Test
    void endEarlyFreesAdjacentRange() {
        var g = gathering().endEarly(0, START.plusSeconds(60));
        assertThat(g.state(START.plusSeconds(60))).isEqualTo(GatheringState.ENDED);
        assertThat(g.schedule().overlaps(new GatheringSchedule(START.plusSeconds(60), START.plusSeconds(3660), null)))
                .isFalse();
        assertThat(g.schedule().endsAt()).isEqualTo(START.plusSeconds(3600));
    }

    @Test
    void earlyEndFreesTheCurrentMinuteIncludingAnEmptyRange() {
        var ended = gathering().endEarly(0, START.plusSeconds(103));
        assertThat(ended.schedule().effectiveEnd()).isEqualTo(START.plusSeconds(60));
        assertThat(ended.schedule()
                        .overlaps(new GatheringSchedule(START.plusSeconds(60), START.plusSeconds(3660), null)))
                .isFalse();
        var empty = gathering().endEarly(0, START.plusSeconds(43));
        assertThat(empty.schedule().effectiveEnd()).isEqualTo(START);
        assertThat(empty.state(START.plusSeconds(43))).isEqualTo(GatheringState.ENDED);
        var covering = new GatheringSchedule(START.minusSeconds(60), START.plusSeconds(3600), null);
        assertThat(empty.schedule().overlaps(covering)).isFalse();
        assertThat(covering.overlaps(empty.schedule())).isFalse();
        var oddStart = new GatheringSchedule(START.plusSeconds(20), START.plusSeconds(3620), null);
        assertThat(oddStart.endEarly(START.plusSeconds(43)).effectiveEnd()).isEqualTo(oddStart.startsAt());
    }

    @Test
    void cancellationAndEndCheckStateAndVersion() {
        var g = gathering();
        error(() -> g.endEarly(0, START.minusSeconds(1)), GatheringErrorCode.WRONG_STATE);
        error(() -> g.cancel(CancelReason.OWNER, 0, START.plusSeconds(3600)), GatheringErrorCode.WRONG_STATE);
        error(() -> g.endEarly(1, START), GatheringErrorCode.STALE_VERSION);
        error(() -> g.cancel(CancelReason.OWNER, 1, START), GatheringErrorCode.STALE_VERSION);
        error(() -> g.edit(GatheringKind.JAM, "x", "", g.schedule(), 1, START), GatheringErrorCode.STALE_VERSION);
        var cancelled = g.cancel(CancelReason.OWNER, 0, START.minusSeconds(1));
        error(() -> cancelled.edit(GatheringKind.JAM, "x", "", g.schedule(), 1, START), GatheringErrorCode.WRONG_STATE);
        assertThat(g.cancel(CancelReason.TAKEDOWN, 0, START.plusSeconds(4000)).cancelReason())
                .isEqualTo(CancelReason.TAKEDOWN);
    }

    @Test
    void liveOwnerAndAdminMustEndEarlyWhileSystemCancellationRemainsAllowed() {
        var g = gathering();
        error(() -> g.cancel(CancelReason.OWNER, 0, START), GatheringErrorCode.WRONG_STATE);
        error(() -> g.cancel(CancelReason.ADMIN, 0, START), GatheringErrorCode.WRONG_STATE);
        assertThat(g.cancel(CancelReason.STUDIO_CLOSED, 0, START).state(START)).isEqualTo(GatheringState.CANCELLED);
        assertThat(g.cancel(CancelReason.OWNER_DELETED, 0, START).state(START)).isEqualTo(GatheringState.CANCELLED);
        assertThat(g.cancel(CancelReason.TAKEDOWN, 0, START).state(START)).isEqualTo(GatheringState.CANCELLED);
    }

    @Test
    void intervalsAreHalfOpen() {
        var a = new GatheringSchedule(START, START.plusSeconds(3600), null);
        assertThat(a.overlaps(new GatheringSchedule(START.plusSeconds(3600), START.plusSeconds(7200), null)))
                .isFalse();
        assertThat(a.overlaps(new GatheringSchedule(START.plusSeconds(3599), START.plusSeconds(7200), null)))
                .isTrue();
    }

    @Test
    void durationAndHorizonBoundaries() {
        error(() -> new GatheringSchedule(START, START.plusSeconds(1799), null), GatheringErrorCode.TOO_SHORT);
        error(() -> new GatheringSchedule(START, START.plusSeconds(43201), null), GatheringErrorCode.TOO_LONG);
        assertThat(new GatheringSchedule(START, START.plusSeconds(43200), null).endsAt())
                .isEqualTo(START.plusSeconds(43200));
        error(
                () -> {
                    new GatheringSchedule(
                                    START.plus(Duration.ofDays(30)),
                                    START.plus(Duration.ofDays(30)).plusSeconds(3600),
                                    null)
                            .validateStart(START);
                    return null;
                },
                GatheringErrorCode.FAR_START);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "x\ny", "x\ty", "x\ry", "x\u2028y", "x\u2029y"})
    void rejectsInvalidTitles(String title) {
        error(() -> GatheringTitle.of(title), GatheringErrorCode.INVALID_TEXT);
    }

    @Test
    void normalizesNfcAndCountsCodePoints() {
        assertThat(GatheringTitle.of("  가  ").value()).isEqualTo("가");
        assertThat(GatheringTitle.of("🎵".repeat(40)).value()).isEqualTo("🎵".repeat(40));
        error(() -> GatheringTitle.of("🎵".repeat(41)), GatheringErrorCode.INVALID_TEXT);
        assertThat(GatheringDescription.of("  a\r\nb  ").value()).isEqualTo("a\nb");
        assertThat(GatheringDescription.of("").value()).isEmpty();
        error(() -> GatheringDescription.of("x".repeat(301)), GatheringErrorCode.INVALID_TEXT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"x\ry", "x\ty", "x\u0000y", "x\u2028y", "x\u2029y"})
    void descriptionAllowsOnlyLf(String text) {
        error(() -> GatheringDescription.of(text), GatheringErrorCode.INVALID_TEXT);
    }

    @Test
    void kstIsDstFreeInSummerAndWinter() {
        assertThat(GatheringSchedule.form(LocalDate.of(2026, 7, 1), "22:00", "24:00")
                        .startsAt())
                .isEqualTo(Instant.parse("2026-07-01T13:00:00Z"));
        assertThat(GatheringSchedule.form(LocalDate.of(2026, 12, 1), "22:00", "00:00")
                        .endsAt())
                .isEqualTo(Instant.parse("2026-12-01T15:00:00Z"));
        error(() -> GatheringSchedule.form(LocalDate.of(2026, 11, 19), "22:00", "22:00"), GatheringErrorCode.TOO_LONG);
        error(
                () -> GatheringSchedule.form(LocalDate.of(2026, 11, 19), "25:00", "22:00"),
                GatheringErrorCode.INVALID_REQUEST);
    }
}
