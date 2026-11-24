package com.jeeklee.loft.playback.infrastructure.external.world;

import com.jeeklee.loft.playback.application.port.ChannelAudience;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.world.application.port.AudienceDirectory;
import com.jeeklee.loft.world.application.port.AudienceSpace;
import com.jeeklee.loft.world.application.port.RoomId;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import org.springframework.stereotype.Component;

/**
 * {@link ChannelAudience} over the world actor's published audience copy (M5 P6, CONTEXT_MAP playback → world): a
 * studio channel is its room, {@code hall} is floor 1 outside every studio; the disconnect grace counts. Memory reads
 * only, never blocks.
 */
@Component
public class WorldChannelAudience implements ChannelAudience {

    private final AudienceDirectory directory;

    public WorldChannelAudience(AudienceDirectory directory) {
        this.directory = directory;
    }

    @Override
    public boolean isInside(MemberId member, ChannelId channel) {
        return directory
                .spaceOf(new ParticipantId(member.value()))
                .map(space -> space.equals(spaceOf(channel)))
                .orElse(false);
    }

    @Override
    public boolean isOccupied(ChannelId channel) {
        return !directory.members(spaceOf(channel)).isEmpty();
    }

    /** The world space of {@code channel}. */
    public static AudienceSpace spaceOf(ChannelId channel) {
        return channel.studioId()
                .<AudienceSpace>map(studio -> new AudienceSpace.Room(new RoomId(studio)))
                .orElse(AudienceSpace.HALL);
    }

    /** The channel of a world space. */
    public static ChannelId channelOf(AudienceSpace space) {
        return switch (space) {
            case AudienceSpace.Room room -> ChannelId.studio(room.room().studioId());
            case AudienceSpace.Hall hall -> ChannelId.HALL;
        };
    }
}
