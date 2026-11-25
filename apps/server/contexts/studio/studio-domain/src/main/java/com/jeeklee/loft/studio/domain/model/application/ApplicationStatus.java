package com.jeeklee.loft.studio.domain.model.application;

/** Lifecycle of a {@link StudioApplication}: PENDING until an admin approves or rejects it. */
public enum ApplicationStatus {
    PENDING,
    APPROVED,
    REJECTED;

    public static ApplicationStatus of(String value) {
        return com.jeeklee.loft.shared.enums.EnumValues.of(ApplicationStatus.class, value);
    }
}
