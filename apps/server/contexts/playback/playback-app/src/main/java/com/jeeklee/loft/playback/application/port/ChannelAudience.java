package com.jeeklee.loft.playback.application.port;

import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.common.MemberId;

/**
 * Who is in a channel's audience, from the world (M5 P6 implements it over the world actor's membership copy):
 * a studio channel = the people inside that studio (grace included), {@code hall} = the people on floor 1 outside
 * every studio. Answers from memory, never blocks. Implemented by playback-infra `WorldChannelAudience`.
 */
public interface ChannelAudience {

    boolean isInside(MemberId member, ChannelId channel);

    boolean isOccupied(ChannelId channel);
}
