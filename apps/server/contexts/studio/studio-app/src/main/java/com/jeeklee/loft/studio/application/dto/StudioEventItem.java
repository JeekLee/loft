package com.jeeklee.loft.studio.application.dto;

import java.time.Instant;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

public record StudioEventItem(
        @NonNull String id,
        @NonNull VenueItem venue,
        boolean ownerIsFriend,
        @NonNull String kind,
        @NonNull String title,
        @NonNull String description,
        @NonNull Instant startsAt,
        @NonNull Instant endsAt,
        @NonNull Instant scheduledEndsAt,
        @NonNull String state,
        @Nullable String cancelReason,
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
