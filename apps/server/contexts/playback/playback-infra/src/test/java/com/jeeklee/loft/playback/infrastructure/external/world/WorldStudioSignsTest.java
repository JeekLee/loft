package com.jeeklee.loft.playback.infrastructure.external.world;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.application.dto.ItemView;
import com.jeeklee.loft.playback.application.dto.NowPlayingView;
import com.jeeklee.loft.playback.application.dto.PlaybackStateView;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.channel.ItemSource;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.playback.infrastructure.config.StudioSignBeans;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import org.junit.jupiter.api.Test;

class WorldStudioSignsTest {
    private PlaybackStateView live(ChannelId channel) {
        var item = new ItemView(
                new ItemId("01930000-0000-7000-8000-000000000001"),
                ItemSource.UPLOAD,
                "upload",
                "song",
                10000,
                null,
                new MemberId("01930000-0000-7000-8000-000000000002"),
                "member",
                true,
                false);
        return new PlaybackStateView(channel, 1, new NowPlayingView(item, 1000, 500), List.of(), 500);
    }

    @Test
    void hallIsInertWhileStudioPublicationOnlyEnqueues() {
        List<String> calls = new ArrayList<>();
        var world = org.mockito.Mockito.mock(com.jeeklee.loft.world.api.internal.WorldPlaybackAccess.class);
        org.mockito.Mockito.doAnswer(call -> {
                    calls.add(call.getArgument(0));
                    return null;
                })
                .when(world)
                .sign(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());
        var enabledExecutor = new CapturingExecutor();
        var enabled = new WorldStudioSigns(
                new StudioSignBeans.SignThreads(enabledExecutor),
                new StudioSignBeans.Debounce(WorldStudioSigns.debounce(world, Clock.systemUTC(), enabledExecutor)));
        try {
            enabled.publish(live(ChannelId.HALL));
            assertThat(enabledExecutor.enqueued).isEmpty();
            enabled.publish(live(ChannelId.studio("public-1")));
            assertThat(enabledExecutor.enqueued).hasSize(1);
            assertThat(calls).isEmpty();
        } finally {
            enabled.destroy();
        }
    }

    /** Records executor handoff without starting any real timer or thread. */
    private static final class CapturingExecutor extends ScheduledThreadPoolExecutor {
        final List<Runnable> enqueued = new ArrayList<>();

        CapturingExecutor() {
            super(1);
        }

        @Override
        public void execute(Runnable task) {
            enqueued.add(task);
        }
    }
}
