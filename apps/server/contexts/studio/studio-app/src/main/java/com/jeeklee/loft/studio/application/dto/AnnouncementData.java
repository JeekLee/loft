package com.jeeklee.loft.studio.application.dto;

import com.jeeklee.loft.studio.domain.model.announcement.StudioAnnouncement;
import java.time.*;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

public record AnnouncementData(
        @NonNull String id,
        @NonNull String title,
        @NonNull String body,
        @NonNull LocalDate startDate,
        @Nullable LocalDate endDate,
        boolean pinned,
        long version,
        @NonNull String state,
        @Nullable Instant endedAt) {
    public static AnnouncementData of(StudioAnnouncement a, Clock clock) {
        var state = a.state(clock.instant());
        return new AnnouncementData(
                a.id().toString(),
                a.title().value(),
                a.body().value(),
                a.startDate(),
                a.endDate(),
                a.pinned(),
                a.version(),
                state.name(),
                state == StudioAnnouncement.State.ENDED ? a.endedAt() : null);
    }
}
