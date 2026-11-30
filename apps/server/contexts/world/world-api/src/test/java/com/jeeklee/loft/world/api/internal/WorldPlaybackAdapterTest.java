package com.jeeklee.loft.world.api.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.world.application.dto.WorldInput;
import com.jeeklee.loft.world.application.port.WorldWireDelivery;
import com.jeeklee.loft.world.application.service.WorldFacade;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class WorldPlaybackAdapterTest {
    private final WorldFacade world = mock(WorldFacade.class);
    private final WorldWireDelivery wire = mock(WorldWireDelivery.class);
    private final WorldPlaybackAdapter adapter = new WorldPlaybackAdapter(world, wire);

    @Test
    void absentChannelStillHasAFencedEmptyReplyOnAQuietFloor() {
        when(world.spaceOf("user")).thenReturn(Optional.empty());
        when(wire.fence("socket")).thenReturn(new WorldWireDelivery.Fence(7, 19, "floor:2"));
        var target = adapter.target("user", "socket");
        assertThat(target).isEqualTo(new WorldPlaybackAccess.Target("user", "socket", null, 7, 19));
        byte[] frame = {1};
        adapter.direct(java.util.Objects.requireNonNull(target), frame);
        verify(wire).direct("socket", new WorldWireDelivery.Fence(7, 19, null), frame);
    }

    @Test
    void aNewAudiencePublishedBeforeItsBaselineCannotReceivePlaybackEarly() {
        when(world.spaceOf("user")).thenReturn(Optional.of(new WorldInput.Space("new-room")));
        when(wire.fence("socket")).thenReturn(new WorldWireDelivery.Fence(7, 19, "studio:old-room"));
        assertThat(adapter.target("user", "socket")).isNull();
        verify(wire, never()).direct(anyString(), any(), any());
    }

    @Test
    void sameSpaceWithAReplacementConnectionCannotEnqueueALateReply() {
        when(world.spaceOf("user")).thenReturn(Optional.of(new WorldInput.Space("public-1")));
        when(world.connections(new WorldInput.Space("public-1"))).thenReturn(Set.of("replacement"));
        adapter.direct(new WorldPlaybackAccess.Target("user", "old", "studio:public-1", 7, 19), new byte[] {1});
        verifyNoInteractions(wire);
    }

    @Test
    void leavingTheRoomRejectsTheReadBeforeFifoEnqueue() {
        when(world.spaceOf("user")).thenReturn(Optional.of(new WorldInput.Space("public-2")));
        adapter.direct(new WorldPlaybackAccess.Target("user", "socket", "studio:public-1", 7, 19), new byte[] {1});
        verifyNoInteractions(wire);
    }
}
