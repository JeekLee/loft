package com.jeeklee.loft.playback.infrastructure.external.world;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.world.api.internal.WorldAccess;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class WorldChannelAudienceTest {

    private static final String LUNA = "0190a000-0000-7000-8000-0000000000aa";
    private static final String SOL = "0190a000-0000-7000-8000-0000000000bb";
    private static final WorldAccess.Space HALL = new WorldAccess.Space(null);
    private static final WorldAccess.Space PUBLIC_1 = new WorldAccess.Space("public-1");

    private final Map<String, WorldAccess.Space> spaces = new HashMap<>();
    private final WorldChannelAudience audience = new WorldChannelAudience(world());

    private WorldAccess world() {
        var world = org.mockito.Mockito.mock(WorldAccess.class);
        org.mockito.Mockito.when(world.spaceOf(org.mockito.ArgumentMatchers.anyString()))
                .thenAnswer(call -> Optional.ofNullable(spaces.get(call.getArgument(0))));
        org.mockito.Mockito.when(world.members(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(call -> spaces.entrySet().stream()
                        .filter(e -> e.getValue().equals(call.getArgument(0)))
                        .map(Map.Entry::getKey)
                        .collect(Collectors.toSet()));
        return world;
    }

    @Test
    void aStudioChannelIsItsRoomAndTheHallIsFloorOneOutsideTheRooms() {
        spaces.put(LUNA, PUBLIC_1);
        spaces.put(SOL, HALL);

        assertThat(audience.isInside(new MemberId(LUNA), ChannelId.studio("public-1")))
                .isTrue();
        assertThat(audience.isInside(new MemberId(LUNA), ChannelId.HALL)).isFalse();
        assertThat(audience.isInside(new MemberId(LUNA), ChannelId.studio("public-2")))
                .isFalse();
        assertThat(audience.isInside(new MemberId(SOL), ChannelId.HALL)).isTrue();
        assertThat(audience.isInside(new MemberId(SOL), ChannelId.studio("public-1")))
                .isFalse();
        assertThat(audience.isOccupied(ChannelId.studio("public-1"))).isTrue();
        assertThat(audience.isOccupied(ChannelId.studio("public-2"))).isFalse();
        assertThat(audience.isOccupied(ChannelId.HALL)).isTrue();
    }

    @Test
    void nobodyIsInsideWhenTheWorldDoesNotKnowThem() {
        assertThat(audience.isInside(new MemberId(LUNA), ChannelId.HALL)).isFalse();
        assertThat(audience.isOccupied(ChannelId.HALL)).isFalse();
    }

    @Test
    void spacesAndChannelsMapBothWays() {
        assertThat(WorldChannelAudience.channelOf(PUBLIC_1)).isEqualTo(ChannelId.studio("public-1"));
        assertThat(WorldChannelAudience.channelOf(HALL)).isEqualTo(ChannelId.HALL);
        assertThat(WorldChannelAudience.spaceOf(ChannelId.studio("public-1"))).isEqualTo(PUBLIC_1);
        assertThat(WorldChannelAudience.spaceOf(ChannelId.HALL)).isEqualTo(HALL);
    }
}
