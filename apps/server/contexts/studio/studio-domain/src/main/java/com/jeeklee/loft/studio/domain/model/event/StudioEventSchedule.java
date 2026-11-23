package com.jeeklee.loft.studio.domain.model.event;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.domain.exception.StudioEventErrorCode;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

@CheckReturnValue
public record StudioEventSchedule(
        Instant startsAt, Instant endsAt, @Nullable Instant endedEarlyAt) {
    public static final ZoneId KST = ZoneId.of("Asia/Seoul");

    public StudioEventSchedule {
        Objects.requireNonNull(startsAt);
        Objects.requireNonNull(endsAt);
        var duration = Duration.between(startsAt, endsAt);
        if (duration.compareTo(Duration.ofMinutes(30)) < 0)
            throw ExceptionCreator.create(StudioEventErrorCode.TOO_SHORT);
        if (duration.compareTo(Duration.ofHours(12)) > 0) throw ExceptionCreator.create(StudioEventErrorCode.TOO_LONG);
        if (endedEarlyAt != null && (endedEarlyAt.isBefore(startsAt) || endedEarlyAt.isAfter(endsAt)))
            throw new IllegalArgumentException("early end outside schedule");
    }

    public static StudioEventSchedule form(LocalDate date, String start, String end) {
        try {
            if (!start.matches("[0-2][0-9]:[0-5][0-9]") || !end.matches("[0-2][0-9]:[0-5][0-9]"))
                throw new IllegalArgumentException("HH:mm required");
            LocalTime s = LocalTime.parse(start), e = LocalTime.parse(end.equals("24:00") ? "00:00" : end);
            var endDate = !e.isAfter(s) ? date.plusDays(1) : date;
            return new StudioEventSchedule(
                    date.atTime(s).atZone(KST).toInstant(),
                    endDate.atTime(e).atZone(KST).toInstant(),
                    null);
        } catch (DateTimeException | IllegalArgumentException ex) {
            throw ExceptionCreator.create(StudioEventErrorCode.INVALID_REQUEST, ex);
        }
    }

    public void validateStart(Instant now) {
        if (startsAt.isBefore(now.truncatedTo(ChronoUnit.MINUTES)))
            throw ExceptionCreator.create(StudioEventErrorCode.PAST_START);
        if (!startsAt.isBefore(now.plus(Duration.ofDays(30))))
            throw ExceptionCreator.create(StudioEventErrorCode.FAR_START);
    }

    public Instant effectiveEnd() {
        return endedEarlyAt == null ? endsAt : endedEarlyAt;
    }

    public boolean overlaps(StudioEventSchedule other) {
        if (!startsAt.isBefore(effectiveEnd()) || !other.startsAt.isBefore(other.effectiveEnd())) return false;
        return startsAt.isBefore(other.effectiveEnd()) && other.startsAt.isBefore(effectiveEnd());
    }

    public StudioEventSchedule endEarly(Instant now) {
        var minute = now.truncatedTo(ChronoUnit.MINUTES);
        return new StudioEventSchedule(startsAt, endsAt, minute.isBefore(startsAt) ? startsAt : minute);
    }
}
