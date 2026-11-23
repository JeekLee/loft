package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.notification.application.port.NotificationPusher;
import com.jeeklee.loft.notification.application.service.NotificationItem;
import com.jeeklee.loft.protocol.v1.*;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class WorldNotificationPusher implements NotificationPusher {
    private final WorldRuntime world;

    public WorldNotificationPusher(WorldRuntime world) {
        this.world = world;
    }

    @Override
    public void changed(UUID recipient, List<NotificationItem> items, long unreadCount) {
        var changed = NotificationsChanged.newBuilder().setUnreadCount((int) Math.min(0xffff_ffffL, unreadCount));
        items.forEach(item -> changed.addUpserted(proto(item)));
        world.outbound()
                .toUser(
                        new ParticipantId(recipient.toString()),
                        ServerMessage.newBuilder()
                                .setNotificationsChanged(changed)
                                .build());
    }

    static com.jeeklee.loft.protocol.v1.NotificationItem proto(NotificationItem item) {
        var result = com.jeeklee.loft.protocol.v1.NotificationItem.newBuilder()
                .setId(item.id())
                .setKind(NotificationKind.valueOf(
                        "NOTIFICATION_KIND_" + item.kind().name()))
                .setCreatedAtMs(item.createdAt().toEpochMilli())
                .setRead(item.read());
        var a = item.actor();
        if (a != null) {
            var actor = NotificationActor.newBuilder().setUserId(a.userId().toString());
            if (a.displayName() != null) actor.setDisplayName(a.displayName());
            if (a.tag() != null) actor.setTag(a.tag());
            result.setActor(actor);
        }
        var s = item.studio();
        if (s != null) {
            var studio = NotificationStudio.newBuilder().setName(s.name());
            if (s.floor() != null) studio.setFloorNumber(s.floor());
            if (s.slot() != null) studio.setSlot(s.slot());
            if (s.reason() != null) studio.setReason(s.reason());
            result.setStudio(studio);
        }
        var f = item.friendRequest();
        if (f != null)
            result.setFriendRequestState(FriendRequestState.valueOf(
                    "FRIEND_REQUEST_STATE_" + f.state().name()));
        var p = item.perform();
        if (p != null)
            result.setPerform(NotificationPerform.newBuilder()
                    .setStudioId(p.studioId())
                    .setFloorNumber(p.floor())
                    .setSlot(p.slot())
                    .setLive(p.live()));
        var m = item.message();
        if (m != null)
            result.setMessage(NotificationMessage.newBuilder()
                    .setConversationId(m.conversationId())
                    .setCount(m.count())
                    .setPreview(m.preview()));
        return result.build();
    }
}
