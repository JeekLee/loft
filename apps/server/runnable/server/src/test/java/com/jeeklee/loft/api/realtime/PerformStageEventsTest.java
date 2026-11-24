package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.application.event.PerformEnded;
import com.jeeklee.loft.playback.application.event.PerformStarted;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.world.application.dto.StageChange;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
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

/** M22 R16 + FWS: the world's stage changes leave the actor as perform events, from one dedicated thread, in order. */
class PerformStageEventsTest {
    private static final String STUDIO = "0190a000-0000-7000-8000-0000000000cc";
    private static final ItemId ITEM = new ItemId("0190a000-0000-7000-8000-0000000000dd");
    private static final MemberId SINGER = new MemberId("0190a000-0000-7000-8000-0000000000ee");
    private static final Instant NOW = Instant.parse("2026-11-16T10:00:00Z");
    private static final StageChange BEGAN =
            new StageChange(StageChange.Kind.BEGAN, STUDIO, ITEM.value(), new ParticipantId(SINGER.value()));
    private static final StageChange ENDED =
            new StageChange(StageChange.Kind.ENDED, STUDIO, ITEM.value(), new ParticipantId(SINGER.value()));

    private final List<Object> published = new CopyOnWriteArrayList<>();
    private final List<String> threads = new CopyOnWriteArrayList<>();
    private volatile Consumer<Object> listener = event -> {};
    private final PerformStageEvents events = TestRealtimeBeans.performStageEvents(
            event -> {
                threads.add(Thread.currentThread().getName());
                listener.accept(event);
                published.add(event);
            },
            Clock.fixed(NOW, ZoneOffset.UTC));

    @AfterEach
    void close() {
        events.close();
    }

    @Test
    void beganAndEndedPublishInOrderFromTheDedicatedThread() throws Exception {
        events.changed(BEGAN);
        events.changed(ENDED);
        events.drain();
        assertThat(published)
                .containsExactly(new PerformStarted(STUDIO, ITEM, SINGER, NOW), new PerformEnded(STUDIO, ITEM, NOW));
        assertThat(threads).allMatch(name -> name.equals(PerformStageEvents.THREAD_NAME));
    }

    @Test
    void aBlockingListenerNeverStallsTheActor() throws Exception {
        var release = new CountDownLatch(1);
        listener = event -> {
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        events.changed(BEGAN);
        events.changed(ENDED);
        // Both calls returned while the listener is still blocked: the caller only enqueued.
        assertThat(published).isEmpty();
        release.countDown();
        events.drain();
        assertThat(published).hasSize(2);
    }

    @Test
    void aFailingListenerDoesNotStopLaterEvents() throws Exception {
        listener = event -> {
            if (event instanceof PerformStarted) throw new IllegalStateException("listener broke");
        };
        events.changed(BEGAN);
        events.changed(ENDED);
        events.drain();
        assertThat(published).containsExactly(new PerformEnded(STUDIO, ITEM, NOW));
    }

    @Test
    void closeDeliversWhatWasQueuedAndDropsLaterCalls() throws Exception {
        events.changed(BEGAN);
        events.close();
        events.changed(ENDED);
        assertThat(published).containsExactly(new PerformStarted(STUDIO, ITEM, SINGER, NOW));
        assertThat(events.awaitTermination(1, TimeUnit.SECONDS)).isTrue();
    }
}
