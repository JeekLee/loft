package com.jeeklee.loft.studio.domain.model.event;

public enum StudioEventKind {
    PERFORMANCE,
    LISTENING,
    JAM,
    MEETUP;

    public static StudioEventKind of(String value) {
        return com.jeeklee.loft.shared.enums.EnumValues.of(StudioEventKind.class, value);
    }
}
