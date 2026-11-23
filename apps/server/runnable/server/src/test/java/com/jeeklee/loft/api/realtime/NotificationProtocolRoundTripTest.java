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
                com.jeeklee.loft.notification.domain.model.notification.NotificationKind.FRIEND_PERFORM_STARTED,
                java.time.Instant.ofEpochMilli(5),
                false,
                new com.jeeklee.loft.notification.application.service.NotificationItem.Actor(
                        java.util.UUID.fromString("0190a000-0000-7000-8000-000000000002"), "새벽", "0001"),
                null,
                null,
                new com.jeeklee.loft.notification.application.service.NotificationItem.Perform("studio-1", 3, 2, true),
                null));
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

    @Test
    void messageItemsCarryKindSevenAndTheMessageOnFieldNine() throws Exception {
        var item = WorldNotificationPusher.proto(new com.jeeklee.loft.notification.application.service.NotificationItem(
                "0190a000-0000-7000-8000-000000000001",
                com.jeeklee.loft.notification.domain.model.notification.NotificationKind.MESSAGE_RECEIVED,
                java.time.Instant.ofEpochMilli(5),
                false,
                new com.jeeklee.loft.notification.application.service.NotificationItem.Actor(
                        java.util.UUID.fromString("0190a000-0000-7000-8000-000000000002"), null, null),
                null,
                null,
                null,
                new com.jeeklee.loft.notification.application.service.NotificationItem.Message(
                        "0190a000-0000-7000-8000-0000000000c1", 3, "안녕 둘째 줄")));
        assertThat(item.getKind().getNumber()).isEqualTo(7);
        assertThat(item.getMessage())
                .isEqualTo(NotificationMessage.newBuilder()
                        .setConversationId("0190a000-0000-7000-8000-0000000000c1")
                        .setCount(3)
                        .setPreview("안녕 둘째 줄")
                        .build());
        assertThat(item.hasPerform()).isFalse();
        assertThat(item.getActor().hasDisplayName())
                .as("a deleted sender renders neutral")
                .isFalse();
        var envelope = ServerMessage.newBuilder()
                .setNotificationsChanged(
                        NotificationsChanged.newBuilder().addUpserted(item).setUnreadCount(1))
                .build();
        assertThat(ServerMessage.parseFrom(envelope.toByteArray())).isEqualTo(envelope);
        // field 9, length-delimited: tag 0x4a; count is field 2 (varint, tag 0x10).
        var only = NotificationItem.newBuilder()
                .setMessage(NotificationMessage.newBuilder().setCount(2))
                .build();
        assertThat(HexFormat.of().formatHex(only.toByteArray())).isEqualTo("4a021002");
    }
}
