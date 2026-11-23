package com.jeeklee.loft.gathering.domain.model.gathering;

import com.jeeklee.loft.gathering.domain.exception.GatheringErrorCode;
import com.jeeklee.loft.gathering.domain.model.common.MemberId;
import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.*;
import java.util.*;
import org.jspecify.annotations.Nullable;

@CheckReturnValue
public record StudioGathering(
        GatheringId id,
        StudioVenue venue,
        @Nullable MemberId ownerId,
        MemberId createdBy,
        GatheringKind kind,
        GatheringTitle title,
        GatheringDescription description,
        GatheringSchedule schedule,
        @Nullable Instant cancelledAt,
        @Nullable CancelReason cancelReason,
        boolean notifyFriends,
        int invitedCount,
        @Nullable UUID clientId,
        int version,
        Instant createdAt,
        Instant updatedAt) {
    public StudioGathering {
        Objects.requireNonNull(id);
        Objects.requireNonNull(venue);
        Objects.requireNonNull(createdBy);
        Objects.requireNonNull(kind);
        Objects.requireNonNull(title);
        Objects.requireNonNull(description);
        Objects.requireNonNull(schedule);
        Objects.requireNonNull(createdAt);
        Objects.requireNonNull(updatedAt);
        if ((cancelledAt == null) != (cancelReason == null) || version < 0 || invitedCount < 0)
            throw new IllegalArgumentException("invalid gathering");
    }

    public static StudioGathering create(
            GatheringId id,
            StudioVenue venue,
            @Nullable UUID owner,
            UUID actor,
            GatheringKind kind,
            String title,
            String description,
            GatheringSchedule schedule,
            boolean notifyFriends,
            UUID clientId,
            Instant now) {
        schedule.validateStart(now);
        return new StudioGathering(
                id,
                venue,
                owner == null ? null : new MemberId(owner),
                new MemberId(actor),
                kind,
                GatheringTitle.of(title),
                GatheringDescription.of(description),
                schedule,
                null,
                null,
                notifyFriends,
                0,
                clientId,
                0,
                now,
                now);
    }

    public StudioGathering withInvitedCount(int count, Instant now) {
        return new StudioGathering(
                id,
                venue,
                ownerId,
                createdBy,
                kind,
                title,
                description,
                schedule,
                cancelledAt,
                cancelReason,
                notifyFriends,
                count,
                clientId,
                version,
                createdAt,
                now);
    }

    public GatheringState state(Instant now) {
        if (cancelledAt != null) return GatheringState.CANCELLED;
        if (now.isBefore(schedule.startsAt())) return GatheringState.SCHEDULED;
        if (now.isBefore(schedule.effectiveEnd())) return GatheringState.LIVE;
        return GatheringState.ENDED;
    }

    public Instant finishedAt() {
        return cancelledAt == null ? schedule.effectiveEnd() : cancelledAt;
    }

    public void checkVersion(int expected) {
        if (expected != version) throw ExceptionCreator.create(GatheringErrorCode.STALE_VERSION);
    }

    public StudioGathering edit(
            GatheringKind kind, String title, String description, GatheringSchedule next, int expected, Instant now) {
        checkVersion(expected);
        var state = state(now);
        if (state == GatheringState.SCHEDULED) next.validateStart(now);
        else if (state == GatheringState.LIVE) {
            if (!schedule.startsAt().equals(next.startsAt()))
                throw ExceptionCreator.create(GatheringErrorCode.START_FIXED);
            if (!next.endsAt().isAfter(now)) throw ExceptionCreator.create(GatheringErrorCode.END_PAST);
        } else throw ExceptionCreator.create(GatheringErrorCode.WRONG_STATE);
        return new StudioGathering(
                id,
                venue,
                ownerId,
                createdBy,
                kind,
                GatheringTitle.of(title),
                GatheringDescription.of(description),
                next,
                cancelledAt,
                cancelReason,
                notifyFriends,
                invitedCount,
                clientId,
                Math.incrementExact(version),
                createdAt,
                now);
    }

    public StudioGathering cancel(CancelReason reason, int expected, Instant now) {
        checkVersion(expected);
        var state = state(now);
        boolean allowed = switch (reason) {
            case OWNER, ADMIN -> state == GatheringState.SCHEDULED;
            case STUDIO_CLOSED, OWNER_DELETED -> state == GatheringState.SCHEDULED || state == GatheringState.LIVE;
            case TAKEDOWN -> true;
        };
        if (!allowed) throw ExceptionCreator.create(GatheringErrorCode.WRONG_STATE);
        return new StudioGathering(
                id,
                venue,
                ownerId,
                createdBy,
                kind,
                title,
                description,
                schedule,
                now,
                reason,
                notifyFriends,
                invitedCount,
                clientId,
                Math.incrementExact(version),
                createdAt,
                now);
    }

    public StudioGathering endEarly(int expected, Instant now) {
        checkVersion(expected);
        if (state(now) != GatheringState.LIVE) throw ExceptionCreator.create(GatheringErrorCode.WRONG_STATE);
        return new StudioGathering(
                id,
                venue,
                ownerId,
                createdBy,
                kind,
                title,
                description,
                schedule.endEarly(now),
                null,
                null,
                notifyFriends,
                invitedCount,
                clientId,
                Math.incrementExact(version),
                createdAt,
                now);
    }
}
