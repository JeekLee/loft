package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.protocol.v1.*;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

class MessageProtocolRoundTripTest {
    @Test
    void messagesChangedUses230AndDirectSequence() throws Exception {
        var empty = ServerMessage.newBuilder()
                .setMessagesChanged(MessagesChanged.getDefaultInstance())
                .build();
        // Same bytes as packages/protocol/test/message.test.ts.
        assertThat(HexFormat.of().formatHex(empty.toByteArray())).isEqualTo("b20e00");
        var envelope = ServerMessage.newBuilder()
                .setMessagesChanged(MessagesChanged.newBuilder()
                        .setConversation(ConversationSummary.newBuilder()
                                .setId("c")
                                .setCounterpart(Counterpart.newBuilder()
                                        .setUserId("gone")
                                        .setDeleted(true))
                                .setRefusal("MSG-002"))
                        .addAdded(MessageItem.newBuilder().setId("m").setBody("<b>x</b>\n둘째"))
                        .setCounterpartReadUpTo("m")
                        .setUnreadConversations(3))
                .build();
        var decoded = ServerMessage.parseFrom(envelope.toByteArray());
        assertThat(decoded).isEqualTo(envelope);
        assertThat(decoded.getSeq()).isZero();
        assertThat(decoded.getMessagesChanged().getConversation().hasLastMessage())
                .isFalse();
        assertThat(decoded.getMessagesChanged()
                        .getConversation()
                        .getCounterpart()
                        .hasDisplayName())
                .isFalse();
    }
}
