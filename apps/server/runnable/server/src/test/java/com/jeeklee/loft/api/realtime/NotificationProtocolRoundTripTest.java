package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.protocol.v1.*;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

class NotificationProtocolRoundTripTest {
    @Test
    void notificationChangedUses220AndDirectSequence() throws Exception {
        var empty = ServerMessage.newBuilder()
                .setNotificationsChanged(NotificationsChanged.getDefaultInstance())
                .build();
        assertThat(HexFormat.of().formatHex(empty.toByteArray())).isEqualTo("e20d00");
        var item = NotificationItem.newBuilder()
                .setId("id")
                .setKind(NotificationKind.NOTIFICATION_KIND_FRIEND_REQUEST_RECEIVED)
                .setCreatedAtMs(123)
                .setRead(true)
                .setActor(NotificationActor.newBuilder().setUserId("user"))
                .setFriendRequestState(FriendRequestState.FRIEND_REQUEST_STATE_CANCELLED);
        var envelope = ServerMessage.newBuilder()
                .setNotificationsChanged(
                        NotificationsChanged.newBuilder().addUpserted(item).setUnreadCount(2))
                .build();
        assertThat(ServerMessage.parseFrom(envelope.toByteArray())).isEqualTo(envelope);
        assertThat(envelope.getSeq()).isZero();
        assertThat(envelope.getNotificationsChanged().getUpserted(0).getActor().hasDisplayName())
                .isFalse();
    }

    @Test
    void friendPerformItemsCarryKindSixAndThePerformOnFieldEight() {
        var item = WorldNotificationPusher.proto(new com.jeeklee.loft.notification.application.service.NotificationItem(
                "0190a000-0000-7000-8000-000000000001",
                com.jeeklee.loft.notification.domain.model.NotificationKind.FRIEND_PERFORM_STARTED,
                java.time.Instant.ofEpochMilli(5),
                false,
                new com.jeeklee.loft.notification.application.service.NotificationItem.Actor(
                        java.util.UUID.fromString("0190a000-0000-7000-8000-000000000002"), "새벽", "0001"),
                null,
                null,
                new com.jeeklee.loft.notification.application.service.NotificationItem.Perform(
                        "studio-1", 3, 2, true)));
        assertThat(item.getKind().getNumber()).isEqualTo(6);
        assertThat(item.getPerform())
                .isEqualTo(NotificationPerform.newBuilder()
                        .setStudioId("studio-1")
                        .setFloorNumber(3)
                        .setSlot(2)
                        .setLive(true)
                        .build());
        // field 8, length-delimited: tag 0x42.
        var only = NotificationItem.newBuilder()
                .setPerform(NotificationPerform.newBuilder().setLive(true))
                .build();
        assertThat(HexFormat.of().formatHex(only.toByteArray())).isEqualTo("42022001");
    }
}
