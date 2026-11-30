package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.shared.support.event.*;
import com.jeeklee.loft.shared.support.realtime.*;
import com.jeeklee.loft.social.api.event.SocialPushEvents;
import com.jeeklee.loft.social.api.realtime.*;
import com.jeeklee.loft.social.application.dto.*;
import com.jeeklee.loft.social.application.port.FriendNotifier;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.infrastructure.external.realtime.*;
import com.jeeklee.loft.world.application.dto.WorldSettings;
import com.jeeklee.loft.world.infrastructure.external.realtime.*;
import java.time.Clock;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.web.socket.WebSocketSession;

class SocialUnjoinedPushTest {
    @Test
    void realConsumersPushBothKindsToEveryUnjoinedTabThroughTheCommonRegistryAndStopAfterClose() {
        var user = UserId.of("0190f0f0-0000-7000-8000-000000000001");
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
        var outbound = new SocialPushDeliveryAdapter(common);
        var mapper = new ObjectMapper().findAndRegisterModules();
        var registry = new EventRegistry(mock(ApplicationContext.class), new EventJson(mapper));
        registry.register(new SocialPushEvents(new SocialFriendPushes(outbound), new SocialMessagePushes(outbound)));
        var source = new SocialChangePushes(new InProcessIntegrationEvents(registry, mapper, Clock.systemUTC()));
        try {
            for (String id : List.of("unjoined-a", "unjoined-b", "other-user")) {
                var socket = mock(WebSocketSession.class);
                when(socket.getId()).thenReturn(id);
                when(socket.isOpen()).thenReturn(true);
                String owner = id.equals("other-user") ? "0190f0f0-0000-7000-8000-000000000002" : user.toString();
                when(socket.getAttributes()).thenReturn(Map.of(RealtimeSessionAttributes.USER_ID, owner));
                connections.register(socket);
                wire.open(id, owner);
                // No JoinWorld, membership lookup or actor command: these are authenticated transport tabs only.
            }
            var change = new MessagesChange(
                    new ConversationSummary(
                            "c",
                            new Counterpart(UUID.randomUUID(), null, null, false, true),
                            null,
                            0,
                            false,
                            "MSG-002"),
                    List.of(),
                    null,
                    0);
            source.changed(Set.of(user), FriendNotifier.Kind.ACCEPTED);
            source.changed(user, change);
            assertThat(sent.keySet()).containsExactlyInAnyOrder("unjoined-a", "unjoined-b");
            for (var frames : sent.values()) {
                assertThat(frames).hasSize(2);
                assertThat(frames.get(0).hasFriendsChanged()).isTrue();
                assertThat(frames.get(1).hasMessagesChanged()).isTrue();
                assertThat(frames).allMatch(frame -> frame.getSeq() == 0);
            }
            assertThat(sent.get("unjoined-a")).containsExactlyElementsOf(sent.get("unjoined-b"));
            wire.closed("unjoined-a");
            source.changed(Set.of(user), FriendNotifier.Kind.SETTINGS);
            assertThat(sent.get("unjoined-a")).hasSize(2);
            assertThat(sent.get("unjoined-b")).hasSize(3);
        } finally {
            connections.destroy();
        }
    }
}
