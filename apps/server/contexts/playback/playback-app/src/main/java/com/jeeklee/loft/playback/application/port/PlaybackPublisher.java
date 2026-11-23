package com.jeeklee.loft.playback.application.port;

import com.jeeklee.loft.playback.application.service.PlaybackStateView;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;

/**
 * Sends a channel's new state to its audience (M5 P6: the realtime adapter's {@code PlaybackState}, seq 0). Called
 * under the channel's lock, in version order: it must only queue the message and return (no socket I/O, no
 * blocking) and must not throw. The realtime adapter (`api.realtime.PlaybackPushes`) implements it.
 */
public interface PlaybackPublisher {

    void publish(ChannelId channel, PlaybackStateView state);
}
