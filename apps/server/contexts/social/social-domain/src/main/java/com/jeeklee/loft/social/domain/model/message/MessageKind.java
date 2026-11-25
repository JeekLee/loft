package com.jeeklee.loft.social.domain.model.message;

public enum MessageKind {
    TEXT,
    GATHERING_INVITE;

    public static MessageKind of(String value) {
        return valueOf(value);
    }
}
