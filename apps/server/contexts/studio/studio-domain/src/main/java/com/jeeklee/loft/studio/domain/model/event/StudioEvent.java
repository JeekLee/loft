package com.jeeklee.loft.studio.domain.model.event;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.domain.exception.StudioEventErrorCode;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import java.time.*;
import java.util.*;
import org.jspecify.annotations.Nullable;

@CheckReturnValue
public record StudioEvent(
        StudioEventId id,
        StudioVenue venue,
        @Nullable MemberId ownerId,
        MemberId createdBy,
        StudioEventKind kind,
        StudioEventTitle title,
        StudioEventDescription description,
        StudioEventSchedule schedule,
        @Nullable Instant cancelledAt,
        @Nullable CancelReason cancelReason,
        boolean notifyFriends,
        int invitedCount,
        @Nullable UUID clientId,
        int version,
        Instant createdAt,
        Instant updatedAt) {
    public StudioEvent {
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

    public static StudioEvent create(
            StudioEventId id,
            StudioVenue venue,
            @Nullable UUID owner,
            UUID actor,
            StudioEventKind kind,
            String title,
            String description,
            StudioEventSchedule schedule,
            boolean notifyFriends,
            UUID clientId,
            Instant now) {
        schedule.validateStart(now);
        return new StudioEvent(
                id,
                venue,
                owner == null ? null : new MemberId(owner.toString()),
                new MemberId(actor.toString()),
                kind,
                StudioEventTitle.of(title),
                StudioEventDescription.of(description),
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

    public StudioEvent withInvitedCount(int count, Instant now) {
        return new StudioEvent(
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

    public StudioEventState state(Instant now) {
        if (cancelledAt != null) return StudioEventState.CANCELLED;
        if (now.isBefore(schedule.startsAt())) return StudioEventState.SCHEDULED;
        if (now.isBefore(schedule.effectiveEnd())) return StudioEventState.LIVE;
        return StudioEventState.ENDED;
    }

    public Instant finishedAt() {
        return cancelledAt == null ? schedule.effectiveEnd() : cancelledAt;
    }

    public void checkVersion(int expected) {
        if (expected != version) throw ExceptionCreator.create(StudioEventErrorCode.STALE_VERSION);
    }

    public StudioEvent edit(
            StudioEventKind kind,
            String title,
            String description,
            StudioEventSchedule next,
            int expected,
            Instant now) {
        checkVersion(expected);
        var state = state(now);
        if (state == StudioEventState.SCHEDULED) next.validateStart(now);
        else if (state == StudioEventState.LIVE) {
            if (!schedule.startsAt().equals(next.startsAt()))
                throw ExceptionCreator.create(StudioEventErrorCode.START_FIXED);
            if (!next.endsAt().isAfter(now)) throw ExceptionCreator.create(StudioEventErrorCode.END_PAST);
        } else throw ExceptionCreator.create(StudioEventErrorCode.WRONG_STATE);
        return new StudioEvent(
                id,
                venue,
                ownerId,
                createdBy,
                kind,
                StudioEventTitle.of(title),
                StudioEventDescription.of(description),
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

    public StudioEvent cancel(CancelReason reason, int expected, Instant now) {
        checkVersion(expected);
        var state = state(now);
        boolean allowed = switch (reason) {
            case OWNER, ADMIN -> state == StudioEventState.SCHEDULED;
            case STUDIO_CLOSED, OWNER_DELETED -> state == StudioEventState.SCHEDULED || state == StudioEventState.LIVE;
            case TAKEDOWN -> true;
        };
        if (!allowed) throw ExceptionCreator.create(StudioEventErrorCode.WRONG_STATE);
        return new StudioEvent(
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

    public StudioEvent endEarly(int expected, Instant now) {
        checkVersion(expected);
        if (state(now) != StudioEventState.LIVE) throw ExceptionCreator.create(StudioEventErrorCode.WRONG_STATE);
        return new StudioEvent(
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
