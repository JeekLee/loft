package com.jeeklee.loft.playback.infrastructure.external.world;

import com.jeeklee.loft.playback.application.port.ChannelAudience;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.world.api.internal.WorldAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * {@link ChannelAudience} over the world actor's published audience copy (M5 P6, CONTEXT_MAP playback → world): a
 * studio channel is its room, {@code hall} is floor 1 outside every studio; the disconnect grace counts. Memory reads
 * only, never blocks.
 */
@Component
@RequiredArgsConstructor
public class WorldChannelAudience implements ChannelAudience {

    private final WorldAccess worldAccess;

    @Override
    public boolean isInside(MemberId member, ChannelId channel) {
        return worldAccess
                .spaceOf(member.value())
                .map(space -> space.equals(spaceOf(channel)))
                .orElse(false);
    }

    @Override
    public boolean isOccupied(ChannelId channel) {
        return !worldAccess.members(spaceOf(channel)).isEmpty();
    }

    /** The world space of {@code channel}. */
    public static WorldAccess.Space spaceOf(ChannelId channel) {
        return new WorldAccess.Space(channel.studioId().orElse(null));
    }

    public static ChannelId channelOf(WorldAccess.Space space) {
        return space.studioId() == null ? ChannelId.HALL : ChannelId.studio(space.studioId());
    }
}
