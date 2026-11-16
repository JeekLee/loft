package com.jeeklee.loft.playback.infrastructure.world;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.application.event.PerformEnded;
import com.jeeklee.loft.playback.application.event.PerformStarted;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.playback.domain.model.ItemId;
import com.jeeklee.loft.playback.domain.model.MemberId;
import com.jeeklee.loft.world.application.port.PerformStage;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** M22 R16: perform start/end leave the channel lock as events, from one dedicated thread, in order. */
class WorldPerformStagesTest {
    private static final String STUDIO = "0190a000-0000-7000-8000-0000000000cc";
    private static final ItemId ITEM = new ItemId("0190a000-0000-7000-8000-0000000000dd");
    private static final MemberId SINGER = new MemberId("0190a000-0000-7000-8000-0000000000ee");
    private static final Instant NOW = Instant.parse("2026-11-16T10:00:00Z");

    private final List<String> stage = new CopyOnWriteArrayList<>();
    private final List<Object> published = new CopyOnWriteArrayList<>();
    private final List<String> threads = new CopyOnWriteArrayList<>();
    private volatile Consumer<Object> listener = event -> {};
    private final PerformEventPublisher events = new PerformEventPublisher(
            event -> {
                threads.add(Thread.currentThread().getName());
                listener.accept(event);
                published.add(event);
            },
            Clock.fixed(NOW, ZoneOffset.UTC));
    private final PerformStage world = new PerformStage() {
        @Override
        public void begin(String studioId, String itemId, ParticipantId performer) {
            stage.add("begin " + itemId);
        }

        @Override
        public void end(String studioId, String itemId) {
            stage.add("end " + itemId);
        }
    };

    @AfterEach
    void close() {
        events.close();
    }

    @Test
    void beginAndEndPublishInOrderFromTheDedicatedThread() throws Exception {
        var stages = new WorldPerformStages(world, true, events);
        stages.begin(ChannelId.studio(STUDIO), ITEM, SINGER);
        stages.end(ChannelId.studio(STUDIO), ITEM);
        events.drain();
        assertThat(stage).containsExactly("begin " + ITEM.value(), "end " + ITEM.value());
        assertThat(published)
                .containsExactly(new PerformStarted(STUDIO, ITEM, SINGER, NOW), new PerformEnded(STUDIO, ITEM, NOW));
        assertThat(threads).allMatch(name -> name.equals(PerformEventPublisher.THREAD_NAME));
    }

    @Test
    void aBlockingListenerNeverStallsTheCallerUnderTheChannelLock() throws Exception {
        var release = new CountDownLatch(1);
        listener = event -> {
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        var stages = new WorldPerformStages(world, true, events);
        stages.begin(ChannelId.studio(STUDIO), ITEM, SINGER);
        stages.end(ChannelId.studio(STUDIO), ITEM);
        // Both calls returned while the listener is still blocked: the caller only enqueued.
        assertThat(stage).hasSize(2);
        assertThat(published).isEmpty();
        release.countDown();
        events.drain();
        assertThat(published).hasSize(2);
    }

    @Test
    void aFailingListenerDoesNotReachPlaybackOrStopLaterEvents() throws Exception {
        listener = event -> {
            if (event instanceof PerformStarted) throw new IllegalStateException("listener broke");
        };
        var stages = new WorldPerformStages(world, true, events);
        stages.begin(ChannelId.studio(STUDIO), ITEM, SINGER);
        stages.end(ChannelId.studio(STUDIO), ITEM);
        events.drain();
        assertThat(published).containsExactly(new PerformEnded(STUDIO, ITEM, NOW));
    }

    @Test
    void disabledStagesAndTheHallPublishNothing() throws Exception {
        new WorldPerformStages(world, false, events).begin(ChannelId.studio(STUDIO), ITEM, SINGER);
        var stages = new WorldPerformStages(world, true, events);
        stages.begin(ChannelId.HALL, ITEM, SINGER);
        stages.end(ChannelId.HALL, ITEM);
        events.drain();
        assertThat(published).isEmpty();
        assertThat(stage).isEmpty();
    }

    @Test
    void closeDeliversWhatWasQueuedAndDropsLaterCalls() throws Exception {
        var stages = new WorldPerformStages(world, true, events);
        stages.begin(ChannelId.studio(STUDIO), ITEM, SINGER);
        events.close();
        stages.end(ChannelId.studio(STUDIO), ITEM);
        assertThat(published).containsExactly(new PerformStarted(STUDIO, ITEM, SINGER, NOW));
        assertThat(events.awaitTermination(1, TimeUnit.SECONDS)).isTrue();
    }
}
