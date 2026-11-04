package com.jeeklee.loft.studio.domain.model;

/** Identity of a {@link StudioNotice}: a UUID v7 string. */
public record NoticeId(String value) {

    public NoticeId {
        value = Uuids.canonical(value, "NoticeId");
    }

    @Override
    public String toString() {
        return value;
    }
}
