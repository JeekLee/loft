package com.jeeklee.loft.studio.domain.model.announcement;

import com.jeeklee.loft.studio.domain.model.studio.StudioId;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import java.time.*;
import java.util.*;
import org.jspecify.annotations.Nullable;

@CheckReturnValue
public record StudioAnnouncement(
        UUID id,
        StudioId studioId,
        AnnouncementTitle title,
        AnnouncementBody body,
        Instant startsAt,
        @Nullable Instant endsAt,
        boolean pinned,
        @Nullable Instant takenDownAt,
        long version,
        Instant createdAt,
        Instant updatedAt) {
    public enum State {
        SCHEDULED,
        ACTIVE,
        ENDED
    }

    public StudioAnnouncement {
        Objects.requireNonNull(id);
        Objects.requireNonNull(studioId);
        Objects.requireNonNull(title);
        Objects.requireNonNull(body);
        Objects.requireNonNull(startsAt);
        Objects.requireNonNull(createdAt);
        Objects.requireNonNull(updatedAt);
        if (version < 0) throw new IllegalArgumentException("Negative announcement version");
    }

    public static StudioAnnouncement create(
            UUID id,
            StudioId studio,
            String title,
            String body,
            LocalDate start,
            @Nullable LocalDate end,
            boolean pinned,
            Instant now) {
        AnnouncementLimits.period(start, end, now);
        return new StudioAnnouncement(
                id,
                studio,
                AnnouncementTitle.of(title),
                AnnouncementBody.of(body),
                AnnouncementDates.start(start),
                AnnouncementDates.end(end),
                pinned,
                null,
                0,
                now,
                now);
    }

    public State state(Instant now) {
        if (takenDownAt != null) return State.ENDED;
        if (now.isBefore(startsAt)) return State.SCHEDULED;
        return endsAt != null && !now.isBefore(endsAt) ? State.ENDED : State.ACTIVE;
    }

    public @Nullable Instant endedAt() {
        return takenDownAt != null ? takenDownAt : endsAt;
    }

    public LocalDate startDate() {
        return AnnouncementDates.date(startsAt);
    }

    public @Nullable LocalDate endDate() {
        return AnnouncementDates.endDate(endsAt);
    }

    public StudioAnnouncement edit(
            String title,
            String body,
            LocalDate start,
            @Nullable LocalDate end,
            boolean pinned,
            long expectedVersion,
            Instant now) {
        checkVersion(expectedVersion);
        if (takenDownAt != null || !startDate().equals(start) || !Objects.equals(endDate(), end))
            AnnouncementLimits.period(start, end, now);
        return new StudioAnnouncement(
                id,
                studioId,
                AnnouncementTitle.of(title),
                AnnouncementBody.of(body),
                AnnouncementDates.start(start),
                AnnouncementDates.end(end),
                pinned,
                null,
                Math.incrementExact(version),
                createdAt,
                now);
    }

    public StudioAnnouncement takeDown(long expectedVersion, Instant now) {
        checkVersion(expectedVersion);
        return new StudioAnnouncement(
                id, studioId, title, body, startsAt, endsAt, pinned, now, Math.incrementExact(version), createdAt, now);
    }

    private void checkVersion(long expected) {
        if (expected != version) throw ExceptionCreator.create(StudioErrorCode.ANNOUNCEMENT_VERSION);
    }
}
