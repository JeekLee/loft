package com.jeeklee.loft.identity.application.port;

import com.jeeklee.loft.identity.application.event.AccountDeleted;

/** Durable facts must join the calling use case transaction; failures propagate to its caller. */
public interface IntegrationEvents {
    void publish(AccountDeleted fact);
}
