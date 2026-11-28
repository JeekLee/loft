package com.jeeklee.loft.notification.infrastructure.external.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.world.api.internal.WorldAccess;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WorldStudioOccupancyTest {
    static final UUID IN = UUID.fromString("0190a000-0000-7000-8000-000000000001");
    static final UUID OUT = UUID.fromString("0190a000-0000-7000-8000-000000000002");

    @Test
    void readsThePublishedRoomCopyWithoutAskingTheActor() {
        var world = mock(WorldAccess.class);
        when(world.roomOf(IN.toString())).thenReturn(Optional.of("studio-1"));
        when(world.roomOf(OUT.toString())).thenReturn(Optional.empty());
        var occupancy = new WorldStudioOccupancy(world);
        assertThat(occupancy.inside(IN, "studio-1")).isTrue();
        assertThat(occupancy.inside(IN, "studio-2")).isFalse();
        assertThat(occupancy.inside(OUT, "studio-1")).isFalse();
        verify(world, never()).locate(any());
    }
}
