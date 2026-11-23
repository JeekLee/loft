package com.jeeklee.loft.message.domain.model;

import com.jeeklee.loft.message.domain.model.conversation.ConversationId;
import com.jeeklee.loft.message.domain.model.message.MessageId;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;

class MessageIdTest {
    @Test
    void canonicalUuidOnly() {
        assertThat(MessageId.parse("0190a0a0-0000-7000-8000-000000000001")).isPresent();
        assertThat(MessageId.parse("0190A0A0-0000-7000-8000-000000000001")).isEmpty();
        assertThat(MessageId.parse("nope")).isEmpty();
        assertThat(MessageId.parse(null)).isEmpty();
        assertThat(ConversationId.parse("0190a0a0-0000-7000-8000-000000000001")).isPresent();
        assertThat(ConversationId.parse("x")).isEmpty();
    }

    @Test
    void ordersByTime() {
        MessageId earlier = new MessageId("0190a0a0-0000-7000-8000-000000000001");
        MessageId later = new MessageId("0190a0a1-0000-7000-8000-000000000000");
        assertThat(earlier.isAfter(later)).isFalse();
        assertThat(later.isAfter(earlier)).isTrue();
        assertThat(later.isAfter(later)).isFalse();
    }
}
