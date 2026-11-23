package com.jeeklee.loft.studio.domain.model.announcement;

import java.time.*;
import org.jspecify.annotations.Nullable;

/** The only calendar/instant conversion for announcements: Korean civil days, exclusive end. */
public final class AnnouncementDates {
    public static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    private AnnouncementDates() {}

    public static Instant start(LocalDate date) {
        return date.atStartOfDay(ZONE).toInstant();
    }

    public static @Nullable Instant end(@Nullable LocalDate date) {
        return date == null ? null : start(date.plusDays(1));
    }

    public static LocalDate date(Instant instant) {
        return instant.atZone(ZONE).toLocalDate();
    }

    public static @Nullable LocalDate endDate(@Nullable Instant instant) {
        return instant == null ? null : date(instant).minusDays(1);
    }
}
