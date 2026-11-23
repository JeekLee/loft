package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.api.config.FeatureProperties;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.studio.application.event.StudioAnnouncementsChanged;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class WorldAnnouncementPusherTest {
    static final class Context {
        final WorldRuntime world = mock(WorldRuntime.class);
        final WorldOutbound outbound = mock(WorldOutbound.class);
        final Clock clock = mock(Clock.class);
        Instant now = Instant.parse("2026-11-19T12:00:00Z");
        final WorldAnnouncementPusher pusher;

        Context(boolean enabled) {
            when(world.outbound()).thenReturn(outbound);
            when(clock.instant()).thenAnswer(invocation -> now);
            pusher = new WorldAnnouncementPusher(
                    world, new FeatureProperties(false, false, false, false, enabled), clock);
        }

        void changed(String id) {
            pusher.changed(new StudioAnnouncementsChanged(new StudioId(id)));
        }

        List<ServerMessage> messages(int count) {
            var messages = ArgumentCaptor.forClass(ServerMessage.class);
            verify(outbound, times(count)).toAll(messages.capture());
            assertThat(messages.getAllValues()).allSatisfy(message -> {
                assertThat(message.getSeq()).isZero();
                assertThat(message.hasScope()).isFalse();
                assertThat(message.getStudioAnnouncementsChanged().getStudioId())
                        .isEmpty();
            });
            return messages.getAllValues();
        }
    }

    @Test
    void mutationBurstsDeduplicateAndSendAtMostOncePerSecond() {
        var context = new Context(true);
        for (int i = 0; i < 100; i++) context.changed("room");
        verifyNoInteractions(context.outbound);
        context.pusher.flush();
        context.pusher.flush();
        context.now = context.now.plusMillis(999);
        for (int i = 0; i < 100; i++) context.changed("room");
        context.pusher.flush();
        context.messages(1);
        context.now = context.now.plusMillis(1);
        context.pusher.flush();
        context.pusher.flush();
        assertThat(context.messages(2))
                .allSatisfy(message -> assertThat(
                                message.getStudioAnnouncementsChanged().getStudioIdsList())
                        .containsExactly("room"));
    }

    @Test
    void manyStudiosAndBulkTakedownsProduceOneGlobalBatch() {
        var context = new Context(true);
        var ids = new ArrayList<String>();
        for (int i = 0; i < 100; i++) {
            String id = "room-" + i;
            ids.add(id);
            for (int edit = 0; edit < 3; edit++) context.changed(id);
        }
        context.pusher.flush();
        assertThat(context.messages(1)
                        .getFirst()
                        .getStudioAnnouncementsChanged()
                        .getStudioIdsList())
                .containsExactlyElementsOf(ids);
        context.now = context.now.plusSeconds(1);
        context.pusher.flush();
        context.messages(1);
    }

    @Test
    void changesDuringFlushSurviveForTheNextWindow() {
        var context = new Context(true);
        var sends = new AtomicInteger();
        doAnswer(invocation -> {
                    if (sends.getAndIncrement() == 0) {
                        context.changed("room");
                        context.changed("later");
                        context.pusher.flush(); // A reentrant flush must respect the already reserved window.
                    }
                    return null;
                })
                .when(context.outbound)
                .toAll(any());
        context.changed("room");
        context.pusher.flush();
        context.pusher.flush();
        context.messages(1);
        context.now = context.now.plusSeconds(1);
        context.pusher.flush();
        var messages = context.messages(2);
        assertThat(messages.getFirst().getStudioAnnouncementsChanged().getStudioIdsList())
                .containsExactly("room");
        assertThat(messages.getLast().getStudioAnnouncementsChanged().getStudioIdsList())
                .containsExactly("room", "later");
    }

    @Test
    void flagOffNeverCollectsOrQueuesHints() {
        var context = new Context(false);
        for (int i = 0; i < 100; i++) context.changed("room-" + i);
        context.pusher.flush();
        context.now = context.now.plusSeconds(1);
        context.pusher.flush();
        verifyNoInteractions(context.world, context.outbound);
    }
}
