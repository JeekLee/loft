package com.jeeklee.loft.playback.infrastructure.external.world;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.world.api.internal.WorldPlaybackAccess;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;

/** R14: playback's begin/end reach the world's stage port for studio channels only, while perform is on. */
class WorldPerformStagesTest {
    private static final String STUDIO = "0190a000-0000-7000-8000-0000000000cc";
    private static final ItemId ITEM = new ItemId("0190a000-0000-7000-8000-0000000000dd");
    private static final MemberId SINGER = new MemberId("0190a000-0000-7000-8000-0000000000ee");

    private final List<String> stage = new CopyOnWriteArrayList<>();
    private final WorldPlaybackAccess world = new WorldPlaybackAccess() {
        public Target target(String user, String connection) {
            return null;
        }

        public void direct(Target target, byte[] frame) {}

        public void sign(String studio, String sign) {}

        @Override
        public void begin(String studioId, String itemId, String performer) {
            stage.add("begin " + studioId + " " + itemId + " " + performer);
        }

        @Override
        public void end(String studioId, String itemId) {
            stage.add("end " + studioId + " " + itemId);
        }
    };

    @Test
    void beginAndEndReachTheWorldStage() {
        var stages = new WorldPerformStages(world);
        stages.begin(ChannelId.studio(STUDIO), ITEM, SINGER);
        stages.end(ChannelId.studio(STUDIO), ITEM);
        assertThat(stage)
                .containsExactly(
                        "begin " + STUDIO + " " + ITEM.value() + " " + SINGER.value(),
                        "end " + STUDIO + " " + ITEM.value());
    }

    @Test
    void theHallReachesNothing() {
        var stages = new WorldPerformStages(world);
        stages.begin(ChannelId.HALL, ITEM, SINGER);
        stages.end(ChannelId.HALL, ITEM);
        assertThat(stage).isEmpty();
    }
}
