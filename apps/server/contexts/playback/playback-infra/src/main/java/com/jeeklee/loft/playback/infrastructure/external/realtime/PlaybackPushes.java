package com.jeeklee.loft.playback.infrastructure.external.realtime;

import com.jeeklee.loft.playback.application.dto.RealtimePlaybackState;
import com.jeeklee.loft.playback.application.port.*;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PlaybackPushes implements PlaybackRealtime {
    private static final System.Logger LOG = System.getLogger(PlaybackPushes.class.getName());
    private final PlaybackAudience playbackAudience;
    private final PlaybackEncoding playbackEncoding;

    @Override
    public void empty(String connection) {
        playbackAudience.direct(connection, playbackEncoding.emptyFrame());
    }

    @Override
    public void publish(RealtimePlaybackState state) {
        try {
            byte[] frame = playbackEncoding.encode(state);
            for (String connection : playbackAudience.connections(state.channelId()))
                playbackAudience.direct(connection, frame);
        } catch (RuntimeException failure) {
            LOG.log(System.Logger.Level.WARNING, "Could not queue playback version " + state.version(), failure);
        }
    }

    @Override
    public void reply(PlaybackAudience.Target target, @Nullable RealtimePlaybackState state) {
        playbackAudience.direct(target, state == null ? playbackEncoding.emptyFrame() : playbackEncoding.encode(state));
    }
}
