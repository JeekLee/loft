package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import org.springframework.stereotype.Service;

/** Listener ring reports; validation and the per-reporter four-second budget are atomic under the channel lock. */
@Service
public class PerformMarginService {
    private final PlaybackEngine engine;

    public PerformMarginService(PlaybackEngine engine) {
        this.engine = engine;
    }

    public void report(
            ChannelId channel,
            MemberId reporter,
            String item,
            long chunks,
            long lateChunks,
            int minMarginMs,
            int p01MarginMs) {
        engine.reportMargin(channel, reporter, item, chunks, lateChunks, minMarginMs, p01MarginMs);
    }
}
