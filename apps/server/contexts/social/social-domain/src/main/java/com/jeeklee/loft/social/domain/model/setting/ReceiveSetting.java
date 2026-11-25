package com.jeeklee.loft.social.domain.model.setting;

/** 쪽지 받기: who may send me a new message. No stored row means {@link #EVERYONE}. */
public enum ReceiveSetting {
    EVERYONE,
    FRIENDS,
    NOBODY;

    public static ReceiveSetting of(@org.jspecify.annotations.Nullable String value) {
        for (ReceiveSetting setting : values()) {
            if (setting.name().equals(value)) return setting;
        }
        throw new IllegalArgumentException("Unknown receiving preference");
    }
}
