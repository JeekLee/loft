package com.jeeklee.loft.notification.infrastructure.listener;

import com.jeeklee.loft.notification.application.service.FriendPerformAlerts;
import com.jeeklee.loft.notification.application.service.NotificationWriter;
import com.jeeklee.loft.notification.domain.model.notification.FriendRequestState;
import com.jeeklee.loft.notification.domain.model.notification.NotificationKind;
import com.jeeklee.loft.notification.domain.model.notification.NotificationPayload;
import com.jeeklee.loft.social.application.event.*;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.*;

/** Storage joins the social transaction; NotificationChanges delivers only after commit. */
@Component
class SocialNotificationSource {
    private final NotificationWriter writer;
    private final FriendPerformAlerts performs;

    SocialNotificationSource(NotificationWriter writer, FriendPerformAlerts performs) {
        this.writer = writer;
        this.performs = performs;
    }

    /** M22 R19: unfriend or block mid-perform ends the live perform items between the two, both directions. */
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void friendshipEnded(FriendshipEnded e) {
        performs.friendshipEnded(e.a().value(), e.b().value());
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void sent(FriendRequestSent e) {
        writer.create(
                e.addressee().value(),
                NotificationKind.FRIEND_REQUEST_RECEIVED,
                e.requester().value(),
                new NotificationPayload.FriendRequest(FriendRequestState.PENDING),
                key("friend-request", e.requester().value(), e.addressee().value(), e.requestCreatedAt()));
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void accepted(FriendRequestAccepted e) {
        writer.create(
                e.requester().value(),
                NotificationKind.FRIEND_REQUEST_ACCEPTED,
                e.addressee().value(),
                new NotificationPayload.FriendAccepted(),
                key("friend-accepted", e.requester().value(), e.addressee().value(), e.friendshipCreatedAt()));
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void closed(FriendRequestClosed e) {
        writer.closeFriendRequest(
                e.addressee().value(),
                key("friend-request", e.requester().value(), e.addressee().value(), e.requestCreatedAt()),
                FriendRequestState.valueOf(e.outcome().name()));
    }

    private static String key(String prefix, java.util.UUID requester, java.util.UUID addressee, Instant at) {
        long micros = Math.addExact(Math.multiplyExact(at.getEpochSecond(), 1_000_000L), at.getNano() / 1_000);
        return prefix + ":" + requester + ":" + addressee + ":" + micros;
    }
}
