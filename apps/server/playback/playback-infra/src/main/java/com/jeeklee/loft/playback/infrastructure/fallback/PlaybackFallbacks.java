package com.jeeklee.loft.playback.infrastructure.fallback;

import com.jeeklee.loft.playback.application.port.ChannelAudience;
import com.jeeklee.loft.playback.application.port.MediaUrls;
import com.jeeklee.loft.playback.application.port.PlaybackPublisher;
import com.jeeklee.loft.playback.application.port.UploadLookup;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.playback.domain.model.MemberId;
import java.util.Optional;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * Stand-ins for the ports M5 P6 implements (the world's audience, the upload BC, the realtime publisher), so the
 * app boots with playback in place and invisible: nobody is in any channel (adding is {@code PLY-005}, nothing
 * plays), no upload exists (and none has media: {@code PLY-007}), and no state reaches a socket. Each steps aside
 * as soon as a real bean exists: an auto-configuration ({@code META-INF/spring/…AutoConfiguration.imports}), so it
 * is evaluated after every component-scanned bean and {@link ConditionalOnMissingBean} is reliable.
 */
@AutoConfiguration
public class PlaybackFallbacks {

    @Bean
    @ConditionalOnMissingBean(ChannelAudience.class)
    ChannelAudience emptyChannelAudience() {
        return new ChannelAudience() {
            @Override
            public boolean isInside(MemberId member, ChannelId channel) {
                return false;
            }

            @Override
            public boolean isOccupied(ChannelId channel) {
                return false;
            }
        };
    }

    @Bean
    @ConditionalOnMissingBean(UploadLookup.class)
    UploadLookup noUploads() {
        return uploadId -> Optional.empty();
    }

    @Bean
    @ConditionalOnMissingBean(PlaybackPublisher.class)
    PlaybackPublisher droppingPlaybackPublisher() {
        return (channel, state) -> {};
    }

    @Bean
    @ConditionalOnMissingBean(MediaUrls.class)
    MediaUrls noMediaUrls() {
        return uploadId -> Optional.empty();
    }
}
