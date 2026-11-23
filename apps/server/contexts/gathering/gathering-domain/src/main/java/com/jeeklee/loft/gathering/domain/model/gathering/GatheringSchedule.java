package com.jeeklee.loft.gathering.domain.model.gathering;

import com.jeeklee.loft.gathering.domain.exception.GatheringErrorCode;
import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

@CheckReturnValue
public record GatheringSchedule(
        Instant startsAt, Instant endsAt, @Nullable Instant endedEarlyAt) {
    public static final ZoneId KST = ZoneId.of("Asia/Seoul");

    public GatheringSchedule {
        Objects.requireNonNull(startsAt);
        Objects.requireNonNull(endsAt);
        var duration = Duration.between(startsAt, endsAt);
        if (duration.compareTo(Duration.ofMinutes(30)) < 0) throw ExceptionCreator.create(GatheringErrorCode.TOO_SHORT);
        if (duration.compareTo(Duration.ofHours(12)) > 0) throw ExceptionCreator.create(GatheringErrorCode.TOO_LONG);
        if (endedEarlyAt != null && (endedEarlyAt.isBefore(startsAt) || endedEarlyAt.isAfter(endsAt)))
            throw new IllegalArgumentException("early end outside schedule");
    }

    public static GatheringSchedule form(LocalDate date, String start, String end) {
        try {
            if (!start.matches("[0-2][0-9]:[0-5][0-9]") || !end.matches("[0-2][0-9]:[0-5][0-9]"))
                throw new IllegalArgumentException("HH:mm required");
            LocalTime s = LocalTime.parse(start), e = LocalTime.parse(end.equals("24:00") ? "00:00" : end);
            var endDate = !e.isAfter(s) ? date.plusDays(1) : date;
            return new GatheringSchedule(
                    date.atTime(s).atZone(KST).toInstant(),
                    endDate.atTime(e).atZone(KST).toInstant(),
                    null);
        } catch (DateTimeException | IllegalArgumentException ex) {
            throw ExceptionCreator.create(GatheringErrorCode.INVALID_REQUEST, ex);
        }
    }

    public void validateStart(Instant now) {
        if (startsAt.isBefore(now.truncatedTo(ChronoUnit.MINUTES)))
            throw ExceptionCreator.create(GatheringErrorCode.PAST_START);
        if (!startsAt.isBefore(now.plus(Duration.ofDays(30))))
            throw ExceptionCreator.create(GatheringErrorCode.FAR_START);
    }

    public Instant effectiveEnd() {
        return endedEarlyAt == null ? endsAt : endedEarlyAt;
    }

    public boolean overlaps(GatheringSchedule other) {
        if (!startsAt.isBefore(effectiveEnd()) || !other.startsAt.isBefore(other.effectiveEnd())) return false;
        return startsAt.isBefore(other.effectiveEnd()) && other.startsAt.isBefore(effectiveEnd());
    }

    public GatheringSchedule endEarly(Instant now) {
        var minute = now.truncatedTo(ChronoUnit.MINUTES);
        return new GatheringSchedule(startsAt, endsAt, minute.isBefore(startsAt) ? startsAt : minute);
    }
}
