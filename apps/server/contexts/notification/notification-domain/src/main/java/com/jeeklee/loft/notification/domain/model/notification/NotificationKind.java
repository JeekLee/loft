package com.jeeklee.loft.notification.domain.model.notification;

public enum NotificationKind {
    STUDIO_APPROVED,
    STUDIO_REJECTED,
    STUDIO_REVOKED,
    FRIEND_REQUEST_RECEIVED,
    FRIEND_REQUEST_ACCEPTED,
    FRIEND_PERFORM_STARTED,
    MESSAGE_RECEIVED;

    public static NotificationKind of(String value) {
        return valueOf(value);
    }
}
