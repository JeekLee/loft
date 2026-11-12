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
}
