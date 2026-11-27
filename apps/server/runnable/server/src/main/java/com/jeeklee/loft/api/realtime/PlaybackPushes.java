package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.playback.application.dto.PlaybackStateView;
import com.jeeklee.loft.playback.application.port.PlaybackPublisher;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.world.application.dto.AudienceSpace;
import com.jeeklee.loft.world.application.dto.RoomId;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Playback's {@link PlaybackPublisher} (M5 P6): a channel's new state goes to every live connection of its audience,
 * read from the world actor's published audience copy, as one direct {@code PlaybackState} (seq 0) queued on each
 * socket's world queue ({@link WorldOutbound#direct}), so it keeps its place behind that socket's baselines.
 *
 * <p>Called under the channel's lock, in version order (Ruling R24): it only reads memory and enqueues, never blocks,
 * never throws.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PlaybackPushes implements PlaybackPublisher {

    private final WorldRealtime worldRealtime;
    private final PlaybackMessages playbackMessages;

    @Override
    public void publish(ChannelId channel, PlaybackStateView state) {
        try {
            ServerMessage message = playbackMessages.state(state);
            for (ConnectionId connection : worldRealtime.audience().connections(spaceOf(channel))) {
                worldRealtime.outbound().direct(connection, message);
            }
        } catch (RuntimeException e) {
            log.warn("Could not queue the playback state of {} (version {})", channel, state.version(), e);
        }
    }

    PlaybackMessages messages() {
        return playbackMessages;
    }

    static AudienceSpace spaceOf(ChannelId channel) {
        return channel.studioId()
                .<AudienceSpace>map(studio -> new AudienceSpace.Room(new RoomId(studio)))
                .orElse(AudienceSpace.HALL);
    }

    static ChannelId channelOf(AudienceSpace space) {
        return switch (space) {
            case AudienceSpace.Room room -> ChannelId.studio(room.room().studioId());
            case AudienceSpace.Hall hall -> ChannelId.HALL;
        };
    }
}
