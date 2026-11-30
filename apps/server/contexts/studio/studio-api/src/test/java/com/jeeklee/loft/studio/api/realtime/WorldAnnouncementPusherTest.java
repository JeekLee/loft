package com.jeeklee.loft.studio.api.realtime;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.studio.application.port.StudioPushDelivery;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class WorldAnnouncementPusherTest {
    static ServerMessage decode(byte[] frame) {
        try {
            return ServerMessage.parseFrom(frame);
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    static final class Context {
        final StudioPushDelivery world = mock(StudioPushDelivery.class);
        final Clock clock = mock(Clock.class);
        Instant now = Instant.parse("2026-11-19T12:00:00Z");
        final WorldAnnouncementPusher pusher;

        Context() {
            when(clock.instant()).thenAnswer(invocation -> now);
            pusher = new WorldAnnouncementPusher(world, clock);
        }

        void changed(String id) {
            pusher.changed(id);
        }

        List<ServerMessage> messages(int count) {
            var messages = ArgumentCaptor.forClass(byte[].class);
            verify(world, times(count)).toAll(messages.capture());
            assertThat(messages.getAllValues().stream()
                            .map(WorldAnnouncementPusherTest::decode)
                            .toList())
                    .allSatisfy(message -> {
                        assertThat(message.getSeq()).isZero();
                        assertThat(message.hasScope()).isFalse();
                        assertThat(message.getStudioAnnouncementsChanged().getStudioId())
                                .isEmpty();
                    });
            return messages.getAllValues().stream()
                    .map(WorldAnnouncementPusherTest::decode)
                    .toList();
        }
    }

    @Test
    void mutationBurstsDeduplicateAndSendAtMostOncePerSecond() {
        var context = new Context();
        for (int i = 0; i < 100; i++) context.changed("room");
        verifyNoInteractions(context.world);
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
        var context = new Context();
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
        var context = new Context();
        var sends = new AtomicInteger();
        doAnswer(invocation -> {
                    if (sends.getAndIncrement() == 0) {
                        context.changed("room");
                        context.changed("later");
                        context.pusher.flush(); // A reentrant flush must respect the already reserved window.
                    }
                    return null;
                })
                .when(context.world)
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
}
