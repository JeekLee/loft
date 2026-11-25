package com.jeeklee.loft.studio.domain.model.studio;

/** Whether a studio is one of the ground floor's public studios or allocated to a user. */
public enum StudioKind {
    PUBLIC,
    ALLOCATED;

    public static StudioKind of(String value) {
        return com.jeeklee.loft.shared.enums.EnumValues.of(StudioKind.class, value);
    }
}
