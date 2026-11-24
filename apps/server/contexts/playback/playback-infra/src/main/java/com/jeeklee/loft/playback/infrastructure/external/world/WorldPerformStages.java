package com.jeeklee.loft.playback.infrastructure.external.world;

import com.jeeklee.loft.playback.application.port.PerformStages;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.world.application.port.PerformStage;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * R14: translate playback's member identity to world's participant identity; the world port only enqueues (this runs
 * under the channel lock). The perform events ({@code PerformStarted}/{@code PerformEnded}) do not start here: they
 * follow the world's stage, which may ignore a begin or drop a stage on its own (M22 FWS, ADR-0031;
 * {@code api.realtime.PerformStageEvents}).
 */
@Component
public class WorldPerformStages implements PerformStages {
    private final PerformStage stage;
    private final boolean enabled;

    WorldPerformStages(PerformStage stage, @Value("${loft.features.perform:false}") boolean enabled) {
        this.stage = stage;
        this.enabled = enabled;
    }

    @Override
    public boolean enabled() {
        return enabled;
    }

    @Override
    public void begin(ChannelId channel, ItemId item, MemberId performer) {
        if (enabled)
            channel.studioId()
                    .ifPresent(studio -> stage.begin(studio, item.value(), new ParticipantId(performer.value())));
    }

    @Override
    public void end(ChannelId channel, ItemId item) {
        if (enabled) channel.studioId().ifPresent(studio -> stage.end(studio, item.value()));
    }
}
