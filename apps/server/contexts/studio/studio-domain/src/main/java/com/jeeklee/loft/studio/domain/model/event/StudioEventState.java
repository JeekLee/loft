package com.jeeklee.loft.studio.domain.model.event;

public enum StudioEventState {
    SCHEDULED,
    LIVE,
    ENDED,
    CANCELLED;

    public static StudioEventState of(String value) {
        return com.jeeklee.loft.shared.enums.EnumValues.of(StudioEventState.class, value);
    }
}
