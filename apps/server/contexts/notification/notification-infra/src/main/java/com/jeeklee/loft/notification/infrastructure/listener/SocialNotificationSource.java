package com.jeeklee.loft.notification.infrastructure.listener;

import com.jeeklee.loft.notification.application.service.FriendPerformAlerts;
import com.jeeklee.loft.notification.application.service.NotificationWriter;
import com.jeeklee.loft.notification.domain.model.notification.FriendRequestState;
import com.jeeklee.loft.notification.domain.model.notification.NotificationKind;
import com.jeeklee.loft.notification.domain.model.notification.NotificationPayload;
import com.jeeklee.loft.social.application.event.*;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.*;

/** Storage joins the social transaction; NotificationChanges delivers only after commit. */
@Component
@RequiredArgsConstructor
class SocialNotificationSource {
    private final NotificationWriter notificationWriter;
    private final FriendPerformAlerts friendPerformAlerts;

    /** M22 R19: unfriend or block mid-perform ends the live perform items between the two, both directions. */
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void friendshipEnded(FriendshipEnded e) {
        friendPerformAlerts.friendshipEnded(e.aId(), e.bId());
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void sent(FriendRequestSent e) {
        notificationWriter.create(
                e.addresseeId(),
                NotificationKind.FRIEND_REQUEST_RECEIVED,
                e.requesterId(),
                new NotificationPayload.FriendRequest(FriendRequestState.PENDING),
                key("friend-request", e.requesterId(), e.addresseeId(), e.requestCreatedAt()));
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void accepted(FriendRequestAccepted e) {
        notificationWriter.create(
                e.requesterId(),
                NotificationKind.FRIEND_REQUEST_ACCEPTED,
                e.addresseeId(),
                new NotificationPayload.FriendAccepted(),
                key("friend-accepted", e.requesterId(), e.addresseeId(), e.friendshipCreatedAt()));
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void closed(FriendRequestClosed e) {
        notificationWriter.closeFriendRequest(
                e.addresseeId(),
                key("friend-request", e.requesterId(), e.addresseeId(), e.requestCreatedAt()),
                FriendRequestState.valueOf(e.outcome().name()));
    }

    private static String key(String prefix, java.util.UUID requester, java.util.UUID addressee, Instant at) {
        long micros = Math.addExact(Math.multiplyExact(at.getEpochSecond(), 1_000_000L), at.getNano() / 1_000);
        return prefix + ":" + requester + ":" + addressee + ":" + micros;
    }
}
