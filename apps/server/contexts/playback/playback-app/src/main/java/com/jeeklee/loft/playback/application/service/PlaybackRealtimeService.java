package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.application.dto.RealtimePlaybackState;
import com.jeeklee.loft.playback.application.port.*;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.shared.exception.AbstractException;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PlaybackRealtimeService {
    private static final System.Logger LOG = System.getLogger(PlaybackRealtimeService.class.getName());
    private final PlaybackEngine playbackEngine;
    private final PerformMarginService performMarginService;
    private final PlaybackAudience playbackAudience;
    private final PlaybackPushExecutor playbackPushExecutor;
    private final PlaybackRealtime playbackRealtime;

    public void request(@Nullable String user, String connection) {
        if (user == null) {
            playbackRealtime.empty(connection);
            return;
        }
        var target = playbackAudience.target(user, connection);
        if (target == null) return;
        playbackPushExecutor.submit(
                connection,
                () -> playbackRealtime.reply(
                        target, stateOrEmpty(target.channel(), connection).state()));
    }

    public void afterBaseline(String user, String connection, @Nullable String channel, long generation, long epoch) {
        if (channel == null) return;
        var target = new PlaybackAudience.Target(user, connection, channel, generation, epoch);
        playbackPushExecutor.submit(connection, () -> {
            var state = stateOrEmpty(channel, connection);
            if (!state.closed()) playbackRealtime.reply(target, state.state());
        });
    }

    public void margin(
            @Nullable String user, String connection, String item, long chunks, long late, int min, int p01) {
        if (user == null) return;
        playbackPushExecutor.submit(
                connection,
                () -> playbackAudience.channelOf(user).ifPresent(channel -> {
                    if (!playbackAudience.connections(channel).contains(connection)) return;
                    performMarginService.report(
                            new ChannelId(channel), new MemberId(user), item, chunks, late, min, p01);
                }));
    }

    public void occupancy(@Nullable String studio, boolean occupied) {
        try {
            playbackEngine.occupancyChanged(studio == null ? ChannelId.HALL : ChannelId.studio(studio), occupied);
        } catch (RuntimeException failure) {
            LOG.log(System.Logger.Level.WARNING, "Playback could not follow occupancy", failure);
        }
    }

    private Read stateOrEmpty(@Nullable String channel, String connection) {
        if (channel == null) return new Read(null, false);
        try {
            return new Read(RealtimePlaybackState.of(playbackEngine.stateOf(new ChannelId(channel))), false);
        } catch (AbstractException failure) {
            if (failure.errorCode() != PlaybackErrorCode.CHANNEL_NOT_FOUND)
                LOG.log(System.Logger.Level.WARNING, "Could not read playback for " + connection, failure);
            return new Read(null, failure.errorCode() == PlaybackErrorCode.CHANNEL_NOT_FOUND);
        } catch (RuntimeException failure) {
            LOG.log(System.Logger.Level.WARNING, "Could not read playback for " + connection, failure);
            return new Read(null, false);
        }
    }

    private record Read(@Nullable RealtimePlaybackState state, boolean closed) {}
}
