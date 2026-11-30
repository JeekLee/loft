package com.jeeklee.loft.social.application.port;

import com.jeeklee.loft.social.application.event.*;

/** Durable producer facts; publication joins the use case transaction. */
public interface IntegrationEvents {
    void publish(FriendRequestSent fact);

    void publish(FriendRequestAccepted fact);

    void publish(FriendRequestClosed fact);

    void publish(FriendshipEnded fact);

    void publish(MessageSent fact);

    void publish(ConversationRead fact);

    void publish(MessagesForgotten fact);

    void publish(MessagesRedacted fact, java.util.List<java.util.UUID> actorIds);
}
