package com.jeeklee.loft.message.domain.model;

import com.jeeklee.loft.message.domain.model.common.UserId;
import com.jeeklee.loft.message.domain.model.conversation.ConversationId;
import com.jeeklee.loft.message.domain.model.message.Message;
import com.jeeklee.loft.message.domain.model.message.MessageBody;
import com.jeeklee.loft.message.domain.model.message.MessageId;
import com.jeeklee.loft.message.domain.model.message.MessageKind;

import static org.assertj.core.api.Assertions.*;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MessageInvitationTest {
    Message message(MessageKind kind, String gathering, String body) {
        return new Message(
                new MessageId(UUID.randomUUID().toString()),
                new ConversationId(UUID.randomUUID().toString()),
                new UserId(UUID.randomUUID()),
                MessageBody.stored(body),
                null,
                false,
                Instant.EPOCH,
                kind,
                gathering);
    }

    @Test
    void invitePreviewAndRedactedPreviewBelongToTheMessageDomain() {
        assertThat(message(MessageKind.GATHERING_INVITE, "g", "공연").preview()).isEqualTo("이벤트 초대: 공연");
        assertThat(message(MessageKind.GATHERING_INVITE, "g", "").preview()).isEqualTo("이벤트 초대");
        assertThat(message(MessageKind.TEXT, null, "안녕\n둘째").preview()).isEqualTo("안녕 둘째");
    }

    @Test
    void gatheringIdIsPresentIfAndOnlyIfTheKindIsInvite() {
        assertThatThrownBy(() -> message(MessageKind.TEXT, "g", "hi")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> message(MessageKind.GATHERING_INVITE, null, "hi"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> message(MessageKind.GATHERING_INVITE, "g", "x".repeat(41)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> message(MessageKind.GATHERING_INVITE, "g", "a\nb"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
