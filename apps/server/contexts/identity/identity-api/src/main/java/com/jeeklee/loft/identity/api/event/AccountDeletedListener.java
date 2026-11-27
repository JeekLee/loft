package com.jeeklee.loft.identity.api.event;

import com.jeeklee.loft.identity.application.port.SocketLogins;
import com.jeeklee.loft.shared.support.event.DeliveryContext;
import com.jeeklee.loft.shared.support.event.IntegrationEventListener;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Sole account-deletion socket consumer. Closing absent/already-closed sockets is idempotent. */
@Component
@RequiredArgsConstructor
public class AccountDeletedListener {
    private final SocketLogins socketLogins;

    public record AccountDeleted(String userId) {}

    @IntegrationEventListener(value = "identity.account-deleted", consumer = "identity.socket-account-deleted")
    public void onAccountDeleted(AccountDeleted event, DeliveryContext context) {
        socketLogins.closeUser(event.userId());
    }
}
