package com.jeeklee.loft.playback.application.port;

import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.common.MemberId;

/** Playback's stage lifecycle. Called under its channel lock: enqueue only, never block or perform I/O. */
public interface PerformStages {
    boolean enabled();

    void begin(ChannelId channel, ItemId item, MemberId performer);

    void end(ChannelId channel, ItemId item);

    PerformStages DISABLED = new PerformStages() {
        @Override
        public boolean enabled() {
            return false;
        }

        @Override
        public void begin(ChannelId channel, ItemId item, MemberId performer) {}

        @Override
        public void end(ChannelId channel, ItemId item) {}
    };
}
