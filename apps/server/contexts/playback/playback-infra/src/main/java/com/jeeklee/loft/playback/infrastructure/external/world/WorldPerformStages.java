package com.jeeklee.loft.playback.infrastructure.external.world;

import com.jeeklee.loft.playback.application.port.PerformStages;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.world.api.internal.WorldPlaybackAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * R14: translate playback's member identity to world's participant identity; the world port only enqueues (this runs
 * under the channel lock). The perform events ({@code PerformStarted}/{@code PerformEnded}) do not start here: they
 * follow the world's stage, which may ignore a begin or drop a stage on its own (M22 FWS, ADR-0031;
 * {@code api.realtime.PerformStageEvents}).
 */
@Component
@RequiredArgsConstructor
public class WorldPerformStages implements PerformStages {
    private final WorldPlaybackAccess worldPlaybackAccess;

    @Override
    public void begin(ChannelId channel, ItemId item, MemberId performer) {
        channel.studioId().ifPresent(studio -> worldPlaybackAccess.begin(studio, item.value(), performer.value()));
    }

    @Override
    public void end(ChannelId channel, ItemId item) {
        channel.studioId().ifPresent(studio -> worldPlaybackAccess.end(studio, item.value()));
    }
}
