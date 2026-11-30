package com.jeeklee.loft.social.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.social.application.event.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MessageDurableFactsTest {
    @Test
    void storedSendAndReadPublishProducerFactsButClientReplayDoesNot() {
        var f = new MessageFixture();
        var a = f.user("sender");
        var b = f.user("recipient");
        String client = UUID.randomUUID().toString();
        var sent = f.service.send(a, b.toString(), "hello", client);
        f.service.send(a, b.toString(), "hello", client);
        verify(f.integrationEvents, times(1))
                .publish(new MessageSent(
                        sent.message().id(),
                        sent.conversation().id(),
                        a.value(),
                        b.value(),
                        "hello",
                        f.clock.instant()));
        f.service.read(b, sent.conversation().id(), sent.message().id());
        verify(f.integrationEvents)
                .publish(new ConversationRead(
                        sent.conversation().id(),
                        b.value(),
                        a.value(),
                        sent.message().id(),
                        true));
    }

    @Test
    void outboxFailurePropagatesToTheProducerInsteadOfBeingSwallowed() {
        var f = new MessageFixture();
        var a = f.user("sender");
        var b = f.user("recipient");
        doThrow(new IllegalStateException("outbox unavailable"))
                .when(f.integrationEvents)
                .publish(any(MessageSent.class));
        assertThatThrownBy(() -> f.send(a, b, "hello"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("outbox unavailable");
        verifyNoInteractions(f.changes);
    }
}
