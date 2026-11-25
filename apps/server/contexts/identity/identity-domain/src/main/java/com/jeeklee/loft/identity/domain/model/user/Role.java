package com.jeeklee.loft.identity.domain.model.user;

/** Service-wide role. Stored as its name. */
public enum Role {
    USER,
    ADMIN;

    public static Role of(String value) {
        return com.jeeklee.loft.shared.enums.EnumValues.of(Role.class, value);
    }
}
