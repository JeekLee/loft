package com.jeeklee.loft.social.application.dto;

import com.jeeklee.loft.social.application.port.*;
import java.time.Instant;
import java.util.List;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

public record SocialView(
        @NonNull List<Friend> friends,
        @NonNull List<Request> received,
        @NonNull List<Request> sent,
        boolean acceptsRequests) {
    public record Location(
            @NonNull FriendPresence.Status status,
            FriendPresence.@Nullable Floor floor,
            @Nullable Room studio,
            FriendPresence.@Nullable Performing performing) {}

    public record Room(@NonNull String id, @NonNull String name, boolean locked) {}

    public record Friend(
            @NonNull SocialMembers.Member user, @NonNull Location presence, FriendStudios.@Nullable Studio studio) {}

    public record Request(
            @NonNull SocialMembers.Member user, @NonNull Instant createdAt) {}
}
