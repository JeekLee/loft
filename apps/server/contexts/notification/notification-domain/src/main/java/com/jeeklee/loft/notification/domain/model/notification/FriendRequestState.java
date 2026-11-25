package com.jeeklee.loft.notification.domain.model.notification;

public enum FriendRequestState {
    PENDING,
    ACCEPTED,
    DECLINED,
    CANCELLED;

    public static FriendRequestState of(String value) {
        return valueOf(value);
    }
}
