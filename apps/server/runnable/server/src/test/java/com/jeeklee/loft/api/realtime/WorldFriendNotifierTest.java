package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.protocol.v1.FriendsChanged;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.social.application.port.FriendNotifier;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.world.api.internal.WorldAccess;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.util.Set;
import org.junit.jupiter.api.Test;

class WorldFriendNotifierTest {
    @Test
    void deliversEachUserEvenWhenAnotherDeliveryFailsAndNeverThrows() {
        var world = mock(WorldAccess.class);
        var message = ServerMessage.newBuilder()
                .setFriendsChanged(FriendsChanged.getDefaultInstance())
                .build();
        var a = UserId.of("0190f0f0-0000-7000-8000-000000000001");
        var b = UserId.of("0190f0f0-0000-7000-8000-000000000002");
        var pa = new ParticipantId(a.value().toString());
        var pb = new ParticipantId(b.value().toString());
        when(world.toUser(pa.value(), message.toByteArray())).thenThrow(new IllegalStateException("failed"));
        var adapter = new WorldFriendNotifier(world);
        assertThatCode(() -> adapter.changed(Set.of(a, b), FriendNotifier.Kind.ACCEPTED))
                .doesNotThrowAnyException();
        verify(world).toUser(pa.value(), message.toByteArray());
        verify(world).toUser(pb.value(), message.toByteArray());
    }
}
