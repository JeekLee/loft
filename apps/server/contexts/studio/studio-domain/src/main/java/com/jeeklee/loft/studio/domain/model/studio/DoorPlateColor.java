package com.jeeklee.loft.studio.domain.model.studio;

public enum DoorPlateColor {
    VIOLET,
    MINT,
    AMBER,
    PINK,
    SKY,
    ORANGE,
    LEAF,
    BONE;

    public static DoorPlateColor of(String value) {
        return com.jeeklee.loft.shared.enums.EnumValues.of(DoorPlateColor.class, value, Enum::name, true);
    }
}
