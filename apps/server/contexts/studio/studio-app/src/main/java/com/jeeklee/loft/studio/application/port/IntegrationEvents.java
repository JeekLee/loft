package com.jeeklee.loft.studio.application.port;

import com.jeeklee.loft.studio.application.event.*;

/** Durable producer facts; publication joins the use case transaction. */
public interface IntegrationEvents {
    void publish(StudioApplicationApproved fact);

    void publish(StudioApplicationRejected fact);

    void publish(StudioRevoked fact);
}
