package com.jeeklee.loft.social.domain.model.setting;

/** 쪽지 받기: who may send me a new message. No stored row means {@link #EVERYONE}. */
public enum ReceiveSetting {
    EVERYONE,
    FRIENDS,
    NOBODY
}
