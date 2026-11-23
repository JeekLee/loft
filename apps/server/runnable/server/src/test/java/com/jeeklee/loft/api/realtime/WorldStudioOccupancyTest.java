package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.world.application.port.RoomId;
import com.jeeklee.loft.world.application.port.RoomMembership;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WorldStudioOccupancyTest {
    static final UUID IN = UUID.fromString("0190a000-0000-7000-8000-000000000001");
    static final UUID OUT = UUID.fromString("0190a000-0000-7000-8000-000000000002");

    @Test
    void readsThePublishedRoomCopyWithoutAskingTheActor() {
        var world = mock(WorldRuntime.class);
        RoomMembership rooms = p ->
                p.equals(new ParticipantId(IN.toString())) ? Optional.of(new RoomId("studio-1")) : Optional.empty();
        when(world.roomMembership()).thenReturn(rooms);
        var occupancy = new WorldStudioOccupancy(world);
        assertThat(occupancy.inside(IN, "studio-1")).isTrue();
        assertThat(occupancy.inside(IN, "studio-2")).isFalse();
        assertThat(occupancy.inside(OUT, "studio-1")).isFalse();
        verify(world, never()).tell(any());
    }
}
