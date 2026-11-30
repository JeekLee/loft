package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.notification.api.event.NotificationPushEvents;
import com.jeeklee.loft.notification.api.realtime.NotificationPushes;
import com.jeeklee.loft.notification.application.dto.NotificationItem;
import com.jeeklee.loft.notification.infrastructure.external.realtime.*;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.shared.support.event.*;
import com.jeeklee.loft.shared.support.realtime.*;
import com.jeeklee.loft.world.api.internal.WorldAccess;
import com.jeeklee.loft.world.application.dto.WorldSettings;
import com.jeeklee.loft.world.infrastructure.external.realtime.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.web.socket.WebSocketSession;

class NotificationPushMigrationTest {
    private static final UUID USER = UUID.fromString("0190f0f0-0000-7000-8000-000000000001");

    @Test
    void baseAndNewPathProduceIdenticalBytesForFullDtosAndUnreadBoundaries() {
        var oldFrames = new ArrayList<byte[]>();
        var world = mock(WorldAccess.class);
        when(world.toUser(eq(USER.toString()), any())).thenAnswer(call -> {
            oldFrames.add(call.getArgument(1));
            return 1;
        });
        var base = new BaseWorldNotificationPusher(world);
        var common = new RealtimeOutboundRegistry();
        var newFrames = new ArrayList<byte[]>();
        common.register("tab", USER.toString(), newFrames::add);
        var registry = registry(common);
        var source = source(registry);
        var items = items();
        // Includes the signed/unsigned boundary and the existing uint32 saturation rule.
        for (long unread : new long[] {0, 1, Integer.MAX_VALUE, 0x8000_0000L, 0xffff_ffffL, Long.MAX_VALUE}) {
            for (var batch : List.of(List.<NotificationItem>of(), items, items.reversed())) {
                base.changed(USER, batch, unread);
                source.changed(USER, batch, unread);
            }
        }
        assertThat(newFrames).hasSize(18);
        assertThat(oldFrames).hasSize(18);
        for (int i = 0; i < oldFrames.size(); i++) assertThat(newFrames.get(i)).containsExactly(oldFrames.get(i));
        assertThat(registry.all()).hasSize(1);
        assertThat(registry.forEvent(new EventEnvelope(
                        UUID.randomUUID(), "notification.view-changed", 1, Instant.EPOCH, null, null)))
                .hasSize(1);
    }

    @Test
    void realSocketOutletsReachBothUnjoinedRecipientTabsOnceAndStopAfterClose() {
        var connections = RealtimeTestConnections.inline();
        var common = new RealtimeOutboundRegistry();
        var sent = new LinkedHashMap<String, List<ServerMessage>>();
        var world = new WorldDelivery(
                WorldSettings.defaults(),
                (socket, frame) -> sent.computeIfAbsent(socket.getId(), ignored -> new ArrayList<>())
                        .add(frame),
                socket -> {},
                Runnable::run,
                10,
                100);
        var wire = new WorldClientDeliveryAdapter(world, connections, common);
        var source = source(registry(common));
        try {
            for (String id : List.of("unjoined-a", "unjoined-b", "other")) {
                var socket = mock(WebSocketSession.class);
                when(socket.getId()).thenReturn(id);
                when(socket.isOpen()).thenReturn(true);
                String owner = id.equals("other") ? UUID.randomUUID().toString() : USER.toString();
                when(socket.getAttributes()).thenReturn(Map.of(RealtimeSessionAttributes.USER_ID, owner));
                connections.register(socket);
                wire.open(id, owner);
            }
            source.changed(USER, items(), 9);
            assertThat(sent.keySet()).containsExactlyInAnyOrder("unjoined-a", "unjoined-b");
            for (var frames : sent.values()) {
                assertThat(frames).hasSize(1);
                assertThat(frames.getFirst().getSeq()).isZero();
                assertThat(frames.getFirst().getNotificationsChanged().getUnreadCount())
                        .isEqualTo(9);
                assertThat(frames.getFirst().getNotificationsChanged().getUpsertedCount())
                        .isEqualTo(items().size());
            }
            assertThat(sent.get("unjoined-a")).containsExactlyElementsOf(sent.get("unjoined-b"));
            wire.closed("unjoined-a");
            source.changed(USER, List.of(), 0);
            assertThat(sent.get("unjoined-a")).hasSize(1);
            assertThat(sent.get("unjoined-b")).hasSize(2);
        } finally {
            connections.destroy();
        }
    }

    private static EventRegistry registry(RealtimeOutboundRegistry common) {
        var mapper = new ObjectMapper().findAndRegisterModules();
        var registry = new EventRegistry(mock(ApplicationContext.class), new EventJson(mapper));
        registry.register(
                new NotificationPushEvents(new NotificationPushes(new NotificationPushDeliveryAdapter(common))));
        return registry;
    }

    private static NotificationChangePushes source(EventRegistry registry) {
        return new NotificationChangePushes(new InProcessIntegrationEvents(
                registry, new ObjectMapper().findAndRegisterModules(), Clock.systemUTC()));
    }

    private static List<NotificationItem> items() {
        var result = new ArrayList<NotificationItem>();
        for (String kind : List.of(
                "STUDIO_APPROVED",
                "STUDIO_REJECTED",
                "STUDIO_REVOKED",
                "FRIEND_REQUEST_RECEIVED",
                "FRIEND_REQUEST_ACCEPTED",
                "FRIEND_PERFORM_STARTED",
                "MESSAGE_RECEIVED")) {
            // All optional DTO branches are encoded independently by the base mapper.
            result.add(new NotificationItem(
                    kind,
                    kind,
                    Instant.ofEpochMilli(123),
                    true,
                    new NotificationItem.Actor(USER, "새벽 🦉", "0001"),
                    new NotificationItem.Studio("방", 3, 2, "이유"),
                    new NotificationItem.FriendRequest("CANCELLED"),
                    new NotificationItem.Perform("room", 3, 2, true),
                    new NotificationItem.Message("conversation", 3, "안녕\n둘째 줄")));
            result.add(
                    new NotificationItem(kind + "-absent", kind, Instant.EPOCH, false, null, null, null, null, null));
            result.add(new NotificationItem(
                    kind + "-neutral",
                    kind,
                    Instant.ofEpochMilli(-1),
                    false,
                    new NotificationItem.Actor(USER, null, null),
                    new NotificationItem.Studio("", null, null, null),
                    new NotificationItem.FriendRequest("PENDING"),
                    new NotificationItem.Perform("", 0, 0, false),
                    new NotificationItem.Message("", 0, "")));
        }
        return result;
    }
}
