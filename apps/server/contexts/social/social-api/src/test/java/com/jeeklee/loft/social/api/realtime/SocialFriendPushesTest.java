package com.jeeklee.loft.social.api.realtime;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.protocol.v1.FriendsChanged;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.social.application.port.SocialPushDelivery;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SocialFriendPushesTest {
    @Test
    void deliversEachUserEvenWhenAnotherDeliveryFailsAndNeverThrows() {
        var world = mock(SocialPushDelivery.class);
        var message = ServerMessage.newBuilder()
                .setFriendsChanged(FriendsChanged.getDefaultInstance())
                .build();
        var a = String.valueOf("0190f0f0-0000-7000-8000-000000000001");
        var b = String.valueOf("0190f0f0-0000-7000-8000-000000000002");
        var pa = a;
        var pb = b;
        when(world.toUser(pa, message.toByteArray())).thenThrow(new IllegalStateException("failed"));
        var adapter = new SocialFriendPushes(world);
        assertThatCode(() -> adapter.changed(Set.of(a, b), "ACCEPTED")).doesNotThrowAnyException();
        verify(world).toUser(pa, message.toByteArray());
        verify(world).toUser(pb, message.toByteArray());
    }
}
