package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.application.port.*;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record SocialView(List<Friend> friends, List<Request> received, List<Request> sent, boolean acceptsRequests) {
    public record Location(
            FriendPresence.Status status,
            FriendPresence.@Nullable Floor floor,
            @Nullable Room studio,
            FriendPresence.@Nullable Performing performing) {}

    public record Room(String id, String name, boolean locked) {}

    public record Friend(SocialMembers.Member user, Location presence, FriendStudios.@Nullable Studio studio) {}

    public record Request(SocialMembers.Member user, Instant createdAt) {}
}
