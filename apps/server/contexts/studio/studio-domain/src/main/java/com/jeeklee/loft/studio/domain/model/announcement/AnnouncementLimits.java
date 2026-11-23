package com.jeeklee.loft.studio.domain.model.announcement;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.jspecify.annotations.Nullable;

public final class AnnouncementLimits {
    private AnnouncementLimits() {}

    public static void period(LocalDate start, @Nullable LocalDate end, Instant now) {
        LocalDate today = AnnouncementDates.date(now);
        if (start == null
                || start.isAfter(today.plusDays(60))
                || (end != null
                        && (end.isBefore(start) || end.isBefore(today) || ChronoUnit.DAYS.between(start, end) >= 30)))
            throw ExceptionCreator.create(StudioErrorCode.INVALID_ANNOUNCEMENT_PERIOD);
    }

    public static void check(List<StudioAnnouncement> existing, StudioAnnouncement candidate, Instant now) {
        if (candidate.state(now) == StudioAnnouncement.State.ENDED) return;
        var others = existing.stream()
                .filter(a -> !a.id().equals(candidate.id()))
                .filter(a -> a.state(now) != StudioAnnouncement.State.ENDED)
                .toList();
        if (others.size() >= 10) throw ExceptionCreator.create(StudioErrorCode.ANNOUNCEMENT_CAP);
        if (candidate.pinned() && others.stream().anyMatch(StudioAnnouncement::pinned))
            throw ExceptionCreator.create(StudioErrorCode.ANNOUNCEMENT_PIN_CAP);
        if (candidate.endsAt() == null && others.stream().anyMatch(a -> a.endsAt() == null))
            throw ExceptionCreator.create(StudioErrorCode.ANNOUNCEMENT_OPEN_CAP);
    }
}
