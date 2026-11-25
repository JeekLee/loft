package com.jeeklee.loft.social.api.response;

import com.jeeklee.loft.social.application.dto.SocialView;
import com.jeeklee.loft.social.application.port.*;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

public final class FriendsResponses {
    private FriendsResponses() {}

    @Schema(name = "FriendsList")
    public record ListView(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            List<Friend> friends,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            List<Request> received,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            List<Request> sent,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            boolean acceptsRequests) {
        public static ListView of(SocialView v) {
            return new ListView(
                    v.friends().stream().map(Friend::of).toList(),
                    v.received().stream().map(Request::of).toList(),
                    v.sent().stream().map(Request::of).toList(),
                    v.acceptsRequests());
        }
    }

    @Schema(name = "FriendAvatar")
    public record Avatar(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String skin,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String hairStyle,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String hairColor,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String outfit,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String accessory) {}

    @Schema(name = "FriendUser")
    public record User(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String userId,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String nickname,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String tag,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            Avatar avatar) {
        static User of(SocialMembers.Member m) {
            var a = m.avatar();
            return new User(
                    m.userId(),
                    m.nickname(),
                    m.tag(),
                    new Avatar(a.skin(), a.hairStyle(), a.hairColor(), a.outfit(), a.accessory()));
        }
    }

    @Schema(name = "FriendOwnedStudio")
    public record Studio(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String id,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String name,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            int floorNumber,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            boolean locked) {}

    @Schema(name = "FriendPresenceFloor")
    public record Floor(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String id,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            int number) {}

    @Schema(name = "FriendPresenceStudio")
    public record Room(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String id,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String name,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            boolean locked) {}

    @Schema(name = "FriendPerforming", description = "The friend performs live in their own studio here")
    public record Performing(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            int floor,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            int slot) {}

    @Schema(name = "FriendPresence")
    public record Presence(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            FriendPresence.Status status,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            Floor floor,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            Room studio,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            Performing performing) {}

    @Schema(name = "Friend")
    public record Friend(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            User user,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            Presence presence,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            Studio studio) {
        static Friend of(SocialView.Friend f) {
            var p = f.presence();
            var floor = p.floor();
            var room = p.studio();
            var owned = f.studio();
            var performing = p.performing();
            return new Friend(
                    User.of(f.user()),
                    new Presence(
                            p.status(),
                            floor == null ? null : new Floor(floor.id(), floor.number()),
                            room == null ? null : new Room(room.id(), room.name(), room.locked()),
                            performing == null ? null : new Performing(performing.floor(), performing.slot())),
                    owned == null ? null : new Studio(owned.id(), owned.name(), owned.floorNumber(), owned.locked()));
        }
    }

    @Schema(name = "FriendPendingRequest")
    public record Request(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            User user,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            Instant createdAt) {
        static Request of(SocialView.Request r) {
            return new Request(User.of(r.user()), r.createdAt());
        }
    }
}
