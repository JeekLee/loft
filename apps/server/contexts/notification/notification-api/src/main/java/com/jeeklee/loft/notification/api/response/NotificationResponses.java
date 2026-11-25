package com.jeeklee.loft.notification.api.response;

import com.jeeklee.loft.notification.application.dto.NotificationItem;
import com.jeeklee.loft.notification.application.service.NotificationService;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.*;
import org.jspecify.annotations.Nullable;

public final class NotificationResponses {
    private NotificationResponses() {}

    @Schema(name = "NotificationPage")
    public record Page(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            List<Item> items,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            long unreadCount,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            String nextBefore) {
        public static Page of(NotificationService.Page page) {
            return new Page(page.items().stream().map(Item::of).toList(), page.unreadCount(), page.nextBefore());
        }
    }

    @Schema(name = "NotificationReadResult")
    public record ReadResult(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            long unreadCount) {}

    @Schema(name = "NotificationItem")
    public record Item(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String id,

            @Schema(
                    requiredMode = Schema.RequiredMode.REQUIRED,
                    allowableValues = {
                        "STUDIO_APPROVED",
                        "STUDIO_REJECTED",
                        "STUDIO_REVOKED",
                        "FRIEND_REQUEST_RECEIVED",
                        "FRIEND_REQUEST_ACCEPTED",
                        "FRIEND_PERFORM_STARTED",
                        "MESSAGE_RECEIVED"
                    })
            String kind,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            Instant createdAt,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            boolean read,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            Actor actor,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            Studio studio,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            FriendRequest friendRequest,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            Perform perform,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            Message message) {
        static Item of(NotificationItem item) {
            var a = item.actor();
            var s = item.studio();
            var f = item.friendRequest();
            var p = item.perform();
            var m = item.message();
            return new Item(
                    item.id(),
                    item.kind(),
                    item.createdAt(),
                    item.read(),
                    a == null ? null : new Actor(a.userId(), a.displayName(), a.tag()),
                    s == null ? null : new Studio(s.name(), s.floor(), s.slot(), s.reason()),
                    f == null ? null : new FriendRequest(f.state()),
                    p == null ? null : new Perform(p.studioId(), p.floor(), p.slot(), p.live()),
                    m == null ? null : new Message(m.conversationId(), m.count(), m.preview()));
        }
    }

    @Schema(name = "NotificationActor")
    public record Actor(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            UUID userId,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            String displayName,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            String tag) {}

    @Schema(name = "NotificationStudio")
    public record Studio(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String name,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            Integer floor,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            Integer slot,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            String reason) {}

    @Schema(
            name = "NotificationPerform",
            description = "A friend's perform in their own studio; live=false once it ended (no visit action)")
    public record Perform(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String studioId,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            int floor,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            int slot,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            boolean live) {}

    @Schema(
            name = "NotificationMessage",
            description = "Unread messages from the actor collapsed into one item: how many, the newest one's"
                    + " conversation and one-line preview (at most 80 code points)")
    public record Message(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String conversationId,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            int count,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String preview) {}

    @Schema(name = "NotificationPreferences")
    public record Preferences(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            boolean friendPerform) {}

    @Schema(name = "NotificationFriendRequest")
    public record FriendRequest(
            @Schema(
                    requiredMode = Schema.RequiredMode.REQUIRED,
                    allowableValues = {"PENDING", "ACCEPTED", "DECLINED", "CANCELLED"})
            String state) {}
}
