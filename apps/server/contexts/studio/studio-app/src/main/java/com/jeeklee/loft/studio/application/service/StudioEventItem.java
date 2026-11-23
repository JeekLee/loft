package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.domain.model.event.CancelReason;
import com.jeeklee.loft.studio.domain.model.event.StudioEventKind;
import com.jeeklee.loft.studio.domain.model.event.StudioEventState;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record StudioEventItem(
        String id,
        VenueItem venue,
        boolean ownerIsFriend,
        StudioEventKind kind,
        String title,
        String description,
        Instant startsAt,
        Instant endsAt,
        Instant scheduledEndsAt,
        StudioEventState state,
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
