package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.api.config.FeatureProperties;
import com.jeeklee.loft.playback.application.port.PlaybackPublisher;
import com.jeeklee.loft.playback.application.service.PlaybackStateView;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.world.application.port.AudienceSpace;
import com.jeeklee.loft.world.application.port.RoomId;
import com.jeeklee.loft.world.domain.model.ConnectionId;
import com.jeeklee.loft.world.domain.model.FloorId;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Playback's {@link PlaybackPublisher} (M5 P6): a channel's new state goes to every live connection of its audience,
 * read from the world actor's published audience copy, as one direct {@code PlaybackState} (seq 0) queued on each
 * socket's world queue ({@link WorldOutbound#direct}), so it keeps its place behind that socket's baselines.
 *
 * <p>Called under the channel's lock, in version order (Ruling R24): it only reads memory and enqueues, never blocks,
 * never throws. With {@code loft.features.playback} off nothing reaches the wire (rule 11).
 */
@Slf4j
@Component
public class PlaybackPushes implements PlaybackPublisher {

    /** The hall is floor 1 (plan "모델 결정"). */
    static final FloorId HALL_FLOOR = new FloorId("1");

    private final WorldRuntime world;
    private final PlaybackMessages messages;
    private final boolean enabled;

    public PlaybackPushes(WorldRuntime world, FeatureProperties features) {
        this.world = world;
        this.messages = new PlaybackMessages(world.worldId());
        this.enabled = features.playback();
    }

    @Override
    public void publish(ChannelId channel, PlaybackStateView state) {
        if (!enabled) {
            return;
        }
        try {
            ServerMessage message = messages.state(state);
            for (ConnectionId connection : world.audience().connections(spaceOf(channel))) {
                world.outbound().direct(connection, message);
            }
        } catch (RuntimeException e) {
            log.warn("Could not queue the playback state of {} (version {})", channel, state.version(), e);
        }
    }

    PlaybackMessages messages() {
        return messages;
    }

    boolean enabled() {
        return enabled;
    }

    static AudienceSpace spaceOf(ChannelId channel) {
        return channel.studioId()
                .<AudienceSpace>map(studio -> new AudienceSpace.Room(new RoomId(studio)))
                .orElse(new AudienceSpace.Hall(HALL_FLOOR));
    }

    static ChannelId channelOf(AudienceSpace space) {
        return switch (space) {
            case AudienceSpace.Room room -> ChannelId.studio(room.room().studioId());
            case AudienceSpace.Hall hall -> ChannelId.HALL;
        };
    }
}
