package com.jeeklee.loft.gathering.application.service;

import com.jeeklee.loft.gathering.domain.model.gathering.CancelReason;
import com.jeeklee.loft.gathering.domain.model.gathering.GatheringKind;
import com.jeeklee.loft.gathering.domain.model.gathering.GatheringState;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record GatheringItem(
        String id,
        VenueItem venue,
        boolean ownerIsFriend,
        GatheringKind kind,
        String title,
        String description,
        Instant startsAt,
        Instant endsAt,
        Instant scheduledEndsAt,
        GatheringState state,
        @Nullable CancelReason cancelReason,
        @Nullable Integer invitedCount,
        @Nullable Boolean notifyFriends,
        int version) {
    public record VenueItem(
            String kind,
            @Nullable String studioId,
            @Nullable String studioKind,
            @Nullable Integer floor,
            @Nullable Integer slot,
            @Nullable String name) {}
}
