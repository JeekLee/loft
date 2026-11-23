package com.jeeklee.loft.message.domain.model;

import com.jeeklee.loft.message.domain.model.common.UserId;
import com.jeeklee.loft.message.domain.model.conversation.ConversationPair;

import static org.assertj.core.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class ConversationPairTest {
    @Test
    void ordersLikePostgresUuidComparison() {
        // Java's UUID.compareTo is signed; PostgreSQL compares bytes unsigned. 8... must sort after 0...
        UUID high = UUID.fromString("80000000-0000-7000-8000-000000000000");
        UUID low = UUID.fromString("00000000-0000-7000-8000-000000000000");
        assertThat(high.compareTo(low)).isNegative(); // the trap
        ConversationPair pair = ConversationPair.of(new UserId(high), new UserId(low));
        assertThat(pair.low().value()).isEqualTo(low);
        assertThat(pair.high().value()).isEqualTo(high);
        assertThat(ConversationPair.of(new UserId(low), new UserId(high))).isEqualTo(pair);
    }

    @Test
    void counterpartOfEachSide() {
        UserId a = new UserId(UUID.randomUUID());
        UserId b = new UserId(UUID.randomUUID());
        ConversationPair pair = ConversationPair.of(a, b);
        assertThat(pair.counterpartOf(a)).isEqualTo(b);
        assertThat(pair.counterpartOf(b)).isEqualTo(a);
        assertThat(pair.contains(a)).isTrue();
        assertThatThrownBy(() -> pair.counterpartOf(new UserId(UUID.randomUUID())))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsSelfPairs() {
        UserId a = new UserId(UUID.randomUUID());
        assertThatThrownBy(() -> ConversationPair.of(a, a)).isInstanceOf(IllegalArgumentException.class);
    }
}
