package com.jeeklee.loft.studio.application.dto;

import com.jeeklee.loft.studio.domain.model.event.CancelReason;
import com.jeeklee.loft.studio.domain.model.event.StudioEventKind;
import com.jeeklee.loft.studio.domain.model.event.StudioEventState;
import java.time.Instant;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

public record StudioEventItem(
        @NonNull String id,
        @NonNull VenueItem venue,
        boolean ownerIsFriend,
        @NonNull StudioEventKind kind,
        @NonNull String title,
        @NonNull String description,
        @NonNull Instant startsAt,
        @NonNull Instant endsAt,
        @NonNull Instant scheduledEndsAt,
        @NonNull StudioEventState state,
        @Nullable CancelReason cancelReason,
        @Nullable Integer invitedCount,
        @Nullable Boolean notifyFriends,
        int version) {
    public record VenueItem(
            @NonNull String kind,
            @Nullable String studioId,
            @Nullable String studioKind,
            @Nullable Integer floor,
            @Nullable Integer slot,
            @Nullable String name) {}
}
