package com.jeeklee.loft.playback.infrastructure.external.world;

import com.jeeklee.loft.playback.application.service.PlaybackEngine;
import com.jeeklee.loft.world.application.dto.AudienceSpace;
import com.jeeklee.loft.world.application.port.OccupancyFeed;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * A room or the hall emptied or filled → {@link PlaybackEngine#occupancyChanged} (M5 P6, Ruling R5: the last one out
 * ends the song, the next one in starts the next item). Called on the world's occupancy executor, never the actor
 * thread (Ruling R24). A lost or failed change is healed by the engine's sweep, which compares every channel's flag
 * with the audience (Ruling R37).
 */
@Component
@RequiredArgsConstructor
class OccupancyRelay implements org.springframework.beans.factory.InitializingBean {

    private static final System.Logger LOG = System.getLogger(OccupancyRelay.class.getName());

    private final PlaybackEngine playbackEngine;
    private final OccupancyFeed occupancyFeed;

    private void changed(AudienceSpace space, boolean occupied) {
        try {
            playbackEngine.occupancyChanged(WorldChannelAudience.channelOf(space), occupied);
        } catch (RuntimeException e) {
            // The engine already backs off and reconciles failed changes in its sweep (Ruling R37) and does not throw
            // them; this only guards the world's executor against anything unexpected.
            LOG.log(System.Logger.Level.WARNING, "Playback could not follow the occupancy of " + space, e);
        }
    }

    @Override
    public void afterPropertiesSet() {
        occupancyFeed.subscribe(this::changed);
    }
}
