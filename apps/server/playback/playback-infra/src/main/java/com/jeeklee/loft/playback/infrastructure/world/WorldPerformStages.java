package com.jeeklee.loft.playback.infrastructure.world;

import com.jeeklee.loft.playback.application.port.PerformStages;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.playback.domain.model.ItemId;
import com.jeeklee.loft.playback.domain.model.MemberId;
import com.jeeklee.loft.world.application.port.PerformStage;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * R14: translate playback's member identity to world's participant identity; the world port only enqueues. M22 R16:
 * the same hook hands {@code PerformStarted}/{@code PerformEnded} to {@link PerformEventPublisher}, which only
 * enqueues too (this runs under the channel lock).
 */
@Component
public class WorldPerformStages implements PerformStages {
    private final PerformStage stage;
    private final boolean enabled;
    private final PerformEventPublisher events;

    WorldPerformStages(
            PerformStage stage,
            @Value("${loft.features.perform:false}") boolean enabled,
            PerformEventPublisher events) {
        this.stage = stage;
        this.enabled = enabled;
        this.events = events;
    }

    @Override
    public boolean enabled() {
        return enabled;
    }

    @Override
    public void begin(ChannelId channel, ItemId item, MemberId performer) {
        if (enabled) {
            channel.studioId().ifPresent(studio -> {
                stage.begin(studio, item.value(), new ParticipantId(performer.value()));
                events.started(studio, item, performer);
            });
        }
    }

    @Override
    public void end(ChannelId channel, ItemId item) {
        if (enabled) {
            channel.studioId().ifPresent(studio -> {
                stage.end(studio, item.value());
                events.ended(studio, item);
            });
        }
    }
}
