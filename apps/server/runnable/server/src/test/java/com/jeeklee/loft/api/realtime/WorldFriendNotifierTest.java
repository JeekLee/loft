package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.api.config.FeatureProperties;
import com.jeeklee.loft.protocol.v1.FriendsChanged;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.social.application.port.FriendNotifier;
import com.jeeklee.loft.social.domain.model.UserId;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.util.Set;
import org.junit.jupiter.api.Test;

class WorldFriendNotifierTest {
    @Test
    void deliversEachUserEvenWhenAnotherDeliveryFailsAndNeverThrows() {
        var world = mock(WorldRuntime.class);
        var outbound = mock(WorldOutbound.class);
        when(world.outbound()).thenReturn(outbound);
        var message = ServerMessage.newBuilder()
                .setFriendsChanged(FriendsChanged.getDefaultInstance())
                .build();
        var a = UserId.of("0190f0f0-0000-7000-8000-000000000001");
        var b = UserId.of("0190f0f0-0000-7000-8000-000000000002");
        var pa = new ParticipantId(a.value().toString());
        var pb = new ParticipantId(b.value().toString());
        when(outbound.toUser(pa, message)).thenThrow(new IllegalStateException("failed"));
        var adapter = new WorldFriendNotifier(world, new FeatureProperties(true, true, true, true, true));
        assertThatCode(() -> adapter.changed(Set.of(a, b), FriendNotifier.Kind.ACCEPTED))
                .doesNotThrowAnyException();
        verify(outbound).toUser(pa, message);
        verify(outbound).toUser(pb, message);
        reset(world);
        new WorldFriendNotifier(world, new FeatureProperties(true, true, true, true, false))
                .changed(Set.of(a), FriendNotifier.Kind.REQUESTED);
        verifyNoInteractions(world);
    }
}
