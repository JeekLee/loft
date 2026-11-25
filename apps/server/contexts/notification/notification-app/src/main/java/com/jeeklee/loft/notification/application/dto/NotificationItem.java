package com.jeeklee.loft.notification.application.dto;

import java.time.Instant;
import java.util.UUID;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

public record NotificationItem(
        @NonNull String id,
        @NonNull String kind,
        @NonNull Instant createdAt,
        boolean read,
        @Nullable Actor actor,
        @Nullable Studio studio,
        @Nullable FriendRequest friendRequest,
        @Nullable Perform perform,
        @Nullable Message message) {
    public record Actor(
            @NonNull UUID userId,
            @Nullable String displayName,
            @Nullable String tag) {}

    public record Studio(
            @NonNull String name,
            @Nullable Integer floor,
            @Nullable Integer slot,
            @Nullable String reason) {}

    public record FriendRequest(@NonNull String state) {}

    public record Perform(@NonNull String studioId, int floor, int slot, boolean live) {}

    public record Message(
            @NonNull String conversationId,
            int count,
            @NonNull String preview) {}
}
