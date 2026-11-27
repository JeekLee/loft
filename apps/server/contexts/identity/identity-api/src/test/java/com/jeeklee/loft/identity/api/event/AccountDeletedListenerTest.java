package com.jeeklee.loft.identity.api.event;

import static org.mockito.Mockito.*;

import com.jeeklee.loft.identity.application.port.SocketLogins;
import org.junit.jupiter.api.Test;

class AccountDeletedListenerTest {
    @Test
    void registrySliceDiscoversTheConsumerAndDecodesItsSubsetRecord() throws Exception {
        var sockets = mock(SocketLogins.class);
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        try (var context = new org.springframework.context.annotation.AnnotationConfigApplicationContext()) {
            context.registerBean(SocketLogins.class, () -> sockets);
            context.registerBean(
                    com.jeeklee.loft.shared.support.event.EventJson.class,
                    () -> new com.jeeklee.loft.shared.support.event.EventJson(mapper));
            context.register(AccountDeletedListener.class, com.jeeklee.loft.shared.support.event.EventRegistry.class);
            context.refresh();
            var registry = context.getBean(com.jeeklee.loft.shared.support.event.EventRegistry.class);
            var envelope = new com.jeeklee.loft.shared.support.event.EventEnvelope(
                    java.util.UUID.randomUUID(),
                    "identity.account-deleted",
                    1,
                    java.time.Instant.EPOCH,
                    "user:user-1",
                    null);
            var listener = registry.consumer("identity.socket-account-deleted");
            org.assertj.core.api.Assertions.assertThat(registry.forEvent(envelope))
                    .containsExactly(listener);
            registry.invoke(
                    listener,
                    mapper.readTree("{\"userId\":\"user-1\",\"deletedAt\":1795737600000}"),
                    new com.jeeklee.loft.shared.support.event.DeliveryContext(envelope, 1));
            verify(sockets).closeUser("user-1");
            verifyNoMoreInteractions(sockets);
        }
    }

    @Test
    void closesOnlyTheDeletedUsersSockets() {
        var sockets = mock(SocketLogins.class);
        var listener = new AccountDeletedListener(sockets);
        listener.onAccountDeleted(new AccountDeletedListener.AccountDeleted("user-1"), null);
        verify(sockets).closeUser("user-1");
        verifyNoMoreInteractions(sockets);
    }
}
