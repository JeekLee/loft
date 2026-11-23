package com.jeeklee.loft.studio.domain.model;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.studio.domain.exception.StudioEventErrorCode;
import com.jeeklee.loft.studio.domain.model.event.CancelReason;
import com.jeeklee.loft.studio.domain.model.event.StudioEvent;
import com.jeeklee.loft.studio.domain.model.event.StudioEventDescription;
import com.jeeklee.loft.studio.domain.model.event.StudioEventId;
import com.jeeklee.loft.studio.domain.model.event.StudioEventKind;
import com.jeeklee.loft.studio.domain.model.event.StudioEventSchedule;
import com.jeeklee.loft.studio.domain.model.event.StudioEventState;
import com.jeeklee.loft.studio.domain.model.event.StudioEventTitle;
import com.jeeklee.loft.studio.domain.model.event.StudioVenue;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class StudioEventTest {
    static final Instant START = Instant.parse("2026-11-19T13:00:00Z");

    StudioEvent gathering() {
        return StudioEvent.create(
                new StudioEventId("019aa6d1-0000-7000-8000-000000000001"),
                new StudioVenue("public-1"),
                null,
                UUID.randomUUID(),
                StudioEventKind.PERFORMANCE,
                " 공연 ",
                " 내용 ",
                new StudioEventSchedule(START, START.plusSeconds(3600), null),
                false,
                UUID.randomUUID(),
                START.minusSeconds(60));
    }

    void error(java.util.concurrent.Callable<?> action, StudioEventErrorCode code) {
        assertThatThrownBy(() -> {
                    var unused = action.call();
                })
                .isInstanceOfSatisfying(
                        AbstractException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    @Test
    void derivesAllStatesAtExactBoundaries() {
        var g = gathering();
        assertThat(g.state(START.minusNanos(1))).isEqualTo(StudioEventState.SCHEDULED);
        assertThat(g.state(START)).isEqualTo(StudioEventState.LIVE);
        assertThat(g.state(START.plusSeconds(3599))).isEqualTo(StudioEventState.LIVE);
        assertThat(g.state(START.plusSeconds(3600))).isEqualTo(StudioEventState.ENDED);
        assertThat(g.cancel(CancelReason.OWNER, 0, START.minusSeconds(1)).state(START))
                .isEqualTo(StudioEventState.CANCELLED);
    }

    @Test
    void editsScheduledAndPreservesImmutableFields() {
        var g = gathering();
        var next = g.edit(
                StudioEventKind.JAM,
                "새 제목",
                "",
                new StudioEventSchedule(START.plusSeconds(120), START.plusSeconds(7200), null),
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
                                StudioEventKind.JAM,
                                "x",
                                "",
                                new StudioEventSchedule(START, START.plusSeconds(7200), null),
                                0,
                                START.plusSeconds(30))
                        .schedule()
                        .endsAt())
                .isEqualTo(START.plusSeconds(7200));
        error(
                () -> g.edit(
                        StudioEventKind.JAM,
                        "x",
                        "",
                        new StudioEventSchedule(START.plusSeconds(60), START.plusSeconds(7200), null),
                        0,
                        START),
                StudioEventErrorCode.START_FIXED);
        error(
                () -> g.edit(StudioEventKind.JAM, "x", "", g.schedule(), 0, START.plusSeconds(3600)),
                StudioEventErrorCode.WRONG_STATE);
        error(
                () -> g.edit(
                        StudioEventKind.JAM,
                        "x",
                        "",
                        new StudioEventSchedule(START, START.plusSeconds(1800), null),
                        0,
                        START.plusSeconds(1800)),
                StudioEventErrorCode.END_PAST);
    }

    @Test
    void endEarlyFreesAdjacentRange() {
        var g = gathering().endEarly(0, START.plusSeconds(60));
        assertThat(g.state(START.plusSeconds(60))).isEqualTo(StudioEventState.ENDED);
        assertThat(g.schedule().overlaps(new StudioEventSchedule(START.plusSeconds(60), START.plusSeconds(3660), null)))
                .isFalse();
        assertThat(g.schedule().endsAt()).isEqualTo(START.plusSeconds(3600));
    }

    @Test
    void earlyEndFreesTheCurrentMinuteIncludingAnEmptyRange() {
        var ended = gathering().endEarly(0, START.plusSeconds(103));
        assertThat(ended.schedule().effectiveEnd()).isEqualTo(START.plusSeconds(60));
        assertThat(ended.schedule()
                        .overlaps(new StudioEventSchedule(START.plusSeconds(60), START.plusSeconds(3660), null)))
                .isFalse();
        var empty = gathering().endEarly(0, START.plusSeconds(43));
        assertThat(empty.schedule().effectiveEnd()).isEqualTo(START);
        assertThat(empty.state(START.plusSeconds(43))).isEqualTo(StudioEventState.ENDED);
        var covering = new StudioEventSchedule(START.minusSeconds(60), START.plusSeconds(3600), null);
        assertThat(empty.schedule().overlaps(covering)).isFalse();
        assertThat(covering.overlaps(empty.schedule())).isFalse();
        var oddStart = new StudioEventSchedule(START.plusSeconds(20), START.plusSeconds(3620), null);
        assertThat(oddStart.endEarly(START.plusSeconds(43)).effectiveEnd()).isEqualTo(oddStart.startsAt());
    }

    @Test
    void cancellationAndEndCheckStateAndVersion() {
        var g = gathering();
        error(() -> g.endEarly(0, START.minusSeconds(1)), StudioEventErrorCode.WRONG_STATE);
        error(() -> g.cancel(CancelReason.OWNER, 0, START.plusSeconds(3600)), StudioEventErrorCode.WRONG_STATE);
        error(() -> g.endEarly(1, START), StudioEventErrorCode.STALE_VERSION);
        error(() -> g.cancel(CancelReason.OWNER, 1, START), StudioEventErrorCode.STALE_VERSION);
        error(() -> g.edit(StudioEventKind.JAM, "x", "", g.schedule(), 1, START), StudioEventErrorCode.STALE_VERSION);
        var cancelled = g.cancel(CancelReason.OWNER, 0, START.minusSeconds(1));
        error(
                () -> cancelled.edit(StudioEventKind.JAM, "x", "", g.schedule(), 1, START),
                StudioEventErrorCode.WRONG_STATE);
        assertThat(g.cancel(CancelReason.TAKEDOWN, 0, START.plusSeconds(4000)).cancelReason())
                .isEqualTo(CancelReason.TAKEDOWN);
    }

    @Test
    void liveOwnerAndAdminMustEndEarlyWhileSystemCancellationRemainsAllowed() {
        var g = gathering();
        error(() -> g.cancel(CancelReason.OWNER, 0, START), StudioEventErrorCode.WRONG_STATE);
        error(() -> g.cancel(CancelReason.ADMIN, 0, START), StudioEventErrorCode.WRONG_STATE);
        assertThat(g.cancel(CancelReason.STUDIO_CLOSED, 0, START).state(START)).isEqualTo(StudioEventState.CANCELLED);
        assertThat(g.cancel(CancelReason.OWNER_DELETED, 0, START).state(START)).isEqualTo(StudioEventState.CANCELLED);
        assertThat(g.cancel(CancelReason.TAKEDOWN, 0, START).state(START)).isEqualTo(StudioEventState.CANCELLED);
    }

    @Test
    void intervalsAreHalfOpen() {
        var a = new StudioEventSchedule(START, START.plusSeconds(3600), null);
        assertThat(a.overlaps(new StudioEventSchedule(START.plusSeconds(3600), START.plusSeconds(7200), null)))
                .isFalse();
        assertThat(a.overlaps(new StudioEventSchedule(START.plusSeconds(3599), START.plusSeconds(7200), null)))
                .isTrue();
    }

    @Test
    void durationAndHorizonBoundaries() {
        error(() -> new StudioEventSchedule(START, START.plusSeconds(1799), null), StudioEventErrorCode.TOO_SHORT);
        error(() -> new StudioEventSchedule(START, START.plusSeconds(43201), null), StudioEventErrorCode.TOO_LONG);
        assertThat(new StudioEventSchedule(START, START.plusSeconds(43200), null).endsAt())
                .isEqualTo(START.plusSeconds(43200));
        error(
                () -> {
                    new StudioEventSchedule(
                                    START.plus(Duration.ofDays(30)),
                                    START.plus(Duration.ofDays(30)).plusSeconds(3600),
                                    null)
                            .validateStart(START);
                    return null;
                },
                StudioEventErrorCode.FAR_START);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "x\ny", "x\ty", "x\ry", "x\u2028y", "x\u2029y"})
    void rejectsInvalidTitles(String title) {
        error(() -> StudioEventTitle.of(title), StudioEventErrorCode.INVALID_TEXT);
    }

    @Test
    void normalizesNfcAndCountsCodePoints() {
        assertThat(StudioEventTitle.of("  가  ").value()).isEqualTo("가");
        assertThat(StudioEventTitle.of("🎵".repeat(40)).value()).isEqualTo("🎵".repeat(40));
        error(() -> StudioEventTitle.of("🎵".repeat(41)), StudioEventErrorCode.INVALID_TEXT);
        assertThat(StudioEventDescription.of("  a\r\nb  ").value()).isEqualTo("a\nb");
        assertThat(StudioEventDescription.of("").value()).isEmpty();
        error(() -> StudioEventDescription.of("x".repeat(301)), StudioEventErrorCode.INVALID_TEXT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"x\ry", "x\ty", "x\u0000y", "x\u2028y", "x\u2029y"})
    void descriptionAllowsOnlyLf(String text) {
        error(() -> StudioEventDescription.of(text), StudioEventErrorCode.INVALID_TEXT);
    }

    @Test
    void kstIsDstFreeInSummerAndWinter() {
        assertThat(StudioEventSchedule.form(LocalDate.of(2026, 7, 1), "22:00", "24:00")
                        .startsAt())
                .isEqualTo(Instant.parse("2026-07-01T13:00:00Z"));
        assertThat(StudioEventSchedule.form(LocalDate.of(2026, 12, 1), "22:00", "00:00")
                        .endsAt())
                .isEqualTo(Instant.parse("2026-12-01T15:00:00Z"));
        error(
                () -> StudioEventSchedule.form(LocalDate.of(2026, 11, 19), "22:00", "22:00"),
                StudioEventErrorCode.TOO_LONG);
        error(
                () -> StudioEventSchedule.form(LocalDate.of(2026, 11, 19), "25:00", "22:00"),
                StudioEventErrorCode.INVALID_REQUEST);
    }
}
