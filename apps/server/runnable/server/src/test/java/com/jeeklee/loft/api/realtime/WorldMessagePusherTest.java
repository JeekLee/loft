package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.api.config.FeatureProperties;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.social.application.dto.ConversationSummary;
import com.jeeklee.loft.social.application.dto.Counterpart;
import com.jeeklee.loft.social.application.dto.MessageItem;
import com.jeeklee.loft.social.application.dto.MessagesChange;
import com.jeeklee.loft.social.application.service.*;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class WorldMessagePusherTest {
    final WorldRuntime world = mock(WorldRuntime.class);
    final WorldOutbound outbound = mock(WorldOutbound.class);
    final UserId user = new UserId(UUID.fromString("0190f0f0-0000-7000-8000-000000000001"));
    final UUID other = UUID.fromString("0190f0f0-0000-7000-8000-000000000002");
    final MessagesChange change = new MessagesChange(
            new ConversationSummary(
                    "c",
                    new Counterpart(other, "솔라", "1234", true, false),
                    new ConversationSummary.LastMessage(
                            "m",
                            false,
                            "안녕 둘째",
                            Instant.ofEpochMilli(1234),
                            com.jeeklee.loft.social.domain.model.message.MessageKind.TEXT),
                    2,
                    false,
                    "MSG-005"),
            List.of(new MessageItem(
                    "m",
                    "c",
                    other,
                    "안녕\n둘째",
                    Instant.ofEpochMilli(1234),
                    com.jeeklee.loft.social.domain.model.message.MessageKind.TEXT,
                    null)),
            "m0",
            3);

    WorldMessagePusherTest() {
        when(world.outbound()).thenReturn(outbound);
    }

    @Test
    void sendsTheReceiversViewDirectlyToAllTheirConnections() {
        new WorldMessagePusher(world, new FeatureProperties(false, false, true, false)).changed(user, change);
        var sent = ArgumentCaptor.forClass(ServerMessage.class);
        verify(outbound).toUser(eq(new ParticipantId(user.toString())), sent.capture());
        var m = sent.getValue();
        assertThat(m.getSeq()).isZero();
        var changed = m.getMessagesChanged();
        assertThat(changed.getUnreadConversations()).isEqualTo(3);
        assertThat(changed.getCounterpartReadUpTo()).isEqualTo("m0");
        var c = changed.getConversation();
        assertThat(c.getId()).isEqualTo("c");
        assertThat(c.getUnreadCount()).isEqualTo(2);
        assertThat(c.getCanSend()).isFalse();
        assertThat(c.getRefusal()).isEqualTo("MSG-005");
        assertThat(c.getCounterpart().getUserId()).isEqualTo(other.toString());
        assertThat(c.getCounterpart().getDisplayName()).isEqualTo("솔라");
        assertThat(c.getCounterpart().getTag()).isEqualTo("1234");
        assertThat(c.getCounterpart().getFriend()).isTrue();
        assertThat(c.getLastMessage().getPreview()).isEqualTo("안녕 둘째");
        assertThat(c.getLastMessage().getSenderIsMe()).isFalse();
        assertThat(c.getLastMessage().getCreatedAtMs()).isEqualTo(1234);
        assertThat(changed.getAdded(0).getBody()).isEqualTo("안녕\n둘째");
        assertThat(changed.getAdded(0).getSenderId()).isEqualTo(other.toString());
        assertThat(changed.getAdded(0).getConversationId()).isEqualTo("c");
    }

    @Test
    void tombstonesAndNullsStayAbsent() {
        var tombstone = new MessagesChange(
                new ConversationSummary(
                        "c", new Counterpart(other, null, null, false, true), null, 0, false, "MSG-002"),
                List.of(),
                null,
                0);
        new WorldMessagePusher(world, new FeatureProperties(false, false, true, false)).changed(user, tombstone);
        var sent = ArgumentCaptor.forClass(ServerMessage.class);
        verify(outbound).toUser(any(), sent.capture());
        var changed = sent.getValue().getMessagesChanged();
        assertThat(changed.hasCounterpartReadUpTo()).isFalse();
        assertThat(changed.getConversation().hasLastMessage()).isFalse();
        assertThat(changed.getConversation().getCounterpart().hasDisplayName()).isFalse();
        assertThat(changed.getConversation().getCounterpart().getDeleted()).isTrue();
    }

    @Test
    void dropsEverythingWhileTheFlagIsOff() {
        new WorldMessagePusher(world, new FeatureProperties(false, false, false, false)).changed(user, change);
        verifyNoInteractions(outbound);
    }

    @Test
    void neverThrows() {
        when(outbound.toUser(any(), any())).thenThrow(new IllegalStateException("closed"));
        assertThatCode(() -> new WorldMessagePusher(world, new FeatureProperties(false, false, true, false))
                        .changed(user, change))
                .doesNotThrowAnyException();
    }
}
