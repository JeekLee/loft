package com.jeeklee.loft.playback.api.event;

import com.jeeklee.loft.playback.application.service.PlaybackRealtimeService;
import com.jeeklee.loft.shared.support.event.*;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PlaybackWorldEvents {
    private final PlaybackRealtimeService playbackRealtimeService;

    public record Baseline(
            String user, String connection, @Nullable String channel, long generation, long epoch) {}

    public record Occupancy(@Nullable String studioId, boolean occupied) {}

    @IntegrationEventListener(value = "world.baseline-queued", consumer = "playback.baseline-queued")
    public void baseline(Baseline event, DeliveryContext context) {
        playbackRealtimeService.afterBaseline(
                event.user(), event.connection(), event.channel(), event.generation(), event.epoch());
    }

    @IntegrationEventListener(value = "world.space-occupancy-changed", consumer = "playback.space-occupancy-changed")
    public void occupancy(Occupancy event, DeliveryContext context) {
        playbackRealtimeService.occupancy(event.studioId(), event.occupied());
    }
}
