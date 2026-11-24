package com.jeeklee.loft.playback.infrastructure.external.world;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.world.application.port.AudienceDirectory;
import com.jeeklee.loft.world.application.port.AudienceSpace;
import com.jeeklee.loft.world.application.port.RoomId;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class WorldChannelAudienceTest {

    private static final String LUNA = "0190a000-0000-7000-8000-0000000000aa";
    private static final String SOL = "0190a000-0000-7000-8000-0000000000bb";
    private static final AudienceSpace HALL = AudienceSpace.HALL;
    private static final AudienceSpace PUBLIC_1 = new AudienceSpace.Room(new RoomId("public-1"));

    private final Map<ParticipantId, AudienceSpace> spaces = new HashMap<>();
    private final WorldChannelAudience audience = new WorldChannelAudience(new AudienceDirectory() {
        @Override
        public Optional<AudienceSpace> spaceOf(ParticipantId participant) {
            return Optional.ofNullable(spaces.get(participant));
        }

        @Override
        public Set<ParticipantId> members(AudienceSpace space) {
            return spaces.entrySet().stream()
                    .filter(e -> e.getValue().equals(space))
                    .map(Map.Entry::getKey)
                    .collect(Collectors.toSet());
        }

        @Override
        public FloorId hallFloor() {
            return new FloorId("1");
        }

        @Override
        public Set<ConnectionId> connections(AudienceSpace space) {
            return Set.of();
        }
    });

    @Test
    void aStudioChannelIsItsRoomAndTheHallIsFloorOneOutsideTheRooms() {
        spaces.put(new ParticipantId(LUNA), PUBLIC_1);
        spaces.put(new ParticipantId(SOL), HALL);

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
