package com.jeeklee.loft.notification.application.service;

import com.jeeklee.loft.notification.domain.model.notification.FriendRequestState;
import com.jeeklee.loft.notification.domain.model.notification.NotificationKind;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record NotificationItem(
        String id,
        NotificationKind kind,
        Instant createdAt,
        boolean read,
        @Nullable Actor actor,
        @Nullable Studio studio,
        @Nullable FriendRequest friendRequest,
        @Nullable Perform perform,
        @Nullable Message message) {
    public record Actor(
            UUID userId,
            @Nullable String displayName,
            @Nullable String tag) {}

    public record Studio(
            String name,
            @Nullable Integer floor,
            @Nullable Integer slot,
            @Nullable String reason) {}

    public record FriendRequest(FriendRequestState state) {}

    public record Perform(String studioId, int floor, int slot, boolean live) {}

    public record Message(String conversationId, int count, String preview) {}
}
