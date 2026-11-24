package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.application.port.ChannelAudience;
import com.jeeklee.loft.playback.application.port.PerformStages;
import com.jeeklee.loft.playback.application.port.PlaybackMetrics;
import com.jeeklee.loft.playback.application.port.PlaybackPublisher;
import com.jeeklee.loft.playback.application.port.PlaybackScheduler;
import com.jeeklee.loft.playback.application.port.StudioSignFeed;
import com.jeeklee.loft.playback.application.port.UploadLookup;
import com.jeeklee.loft.playback.application.repository.PlaybackChannelRepository;
import java.time.Clock;

public final class TestPlaybackEngines {
    public static PlaybackEngine create(
            PlaybackChannelRepository channels,
            ChannelAudience audience,
            UploadLookup uploads,
            PlaybackPublisher publisher,
            PlaybackScheduler scheduler,
            Clock clock,
            PlaybackChannelTransactions transactions,
            PerformStages stages,
            PlaybackMetrics metrics) {
        return create(
                channels,
                audience,
                uploads,
                publisher,
                scheduler,
                clock,
                transactions,
                stages,
                metrics,
                StudioSignFeed.DISABLED);
    }

    public static PlaybackEngine create(
            PlaybackChannelRepository channels,
            ChannelAudience audience,
            UploadLookup uploads,
            PlaybackPublisher publisher,
            PlaybackScheduler scheduler,
            Clock clock,
            PlaybackChannelTransactions transactions,
            PerformStages stages,
            PlaybackMetrics metrics,
            StudioSignFeed signs) {
        var engine = new PlaybackEngine(
                channels, audience, uploads, publisher, scheduler, clock, transactions, stages, metrics, signs);
        engine.afterPropertiesSet();
        return engine;
    }

    public static PlaybackEngine create(
            PlaybackChannelRepository channels,
            ChannelAudience audience,
            UploadLookup uploads,
            PlaybackPublisher publisher,
            PlaybackScheduler scheduler,
            Clock clock,
            PlaybackChannelTransactions transactions) {
        return create(
                channels,
                audience,
                uploads,
                publisher,
                scheduler,
                clock,
                transactions,
                PerformStages.DISABLED,
                PlaybackMetrics.NONE);
    }
}
