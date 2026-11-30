package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.application.dto.*;
import com.jeeklee.loft.playback.application.port.*;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PlaybackPublications implements PlaybackPublisher {
    private final PlaybackRealtime playbackRealtime;

    @Override
    public void publish(ChannelId channel, PlaybackStateView state) {
        playbackRealtime.publish(RealtimePlaybackState.of(state));
    }
}
