package com.jeeklee.loft.studio.domain.model.event;

public enum CancelReason {
    OWNER,
    ADMIN,
    TAKEDOWN,
    STUDIO_CLOSED,
    OWNER_DELETED;

    public static CancelReason of(String value) {
        return com.jeeklee.loft.shared.enums.EnumValues.of(CancelReason.class, value);
    }
}
