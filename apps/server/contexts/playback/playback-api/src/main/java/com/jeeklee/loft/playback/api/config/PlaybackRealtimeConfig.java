package com.jeeklee.loft.playback.api.config;

import com.jeeklee.loft.playback.api.realtime.PlaybackMessages;
import com.jeeklee.loft.playback.application.port.PlaybackAudience;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
public class PlaybackRealtimeConfig {
    @Bean
    PlaybackMessages playbackMessages(PlaybackAudience audience) {
        return new PlaybackMessages(audience.worldId(), audience.hallFloor());
    }
}
