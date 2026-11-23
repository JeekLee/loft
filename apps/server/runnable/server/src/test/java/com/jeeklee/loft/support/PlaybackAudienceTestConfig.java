package com.jeeklee.loft.support;

import com.jeeklee.loft.playback.application.port.ChannelAudience;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** KI-069: background playback tasks read real volatile answers, never a mock being re-stubbed. */
@TestConfiguration(proxyBeanMethods = false)
public class PlaybackAudienceTestConfig {
    @Bean
    @Primary
    Audience playbackTestAudience() {
        return new Audience();
    }

    public static final class Audience implements ChannelAudience {
        private volatile boolean inside;
        private volatile boolean occupied;

        public void inside(boolean value) {
            inside = value;
        }

        public void occupied(boolean value) {
            occupied = value;
        }

        public void reset() {
            inside = false;
            occupied = false;
        }

        @Override
        public boolean isInside(MemberId member, ChannelId channel) {
            return inside;
        }

        @Override
        public boolean isOccupied(ChannelId channel) {
            return occupied;
        }
    }
}
