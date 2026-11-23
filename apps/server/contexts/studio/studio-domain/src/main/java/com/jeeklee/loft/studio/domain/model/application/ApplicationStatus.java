package com.jeeklee.loft.studio.domain.model.application;

/** Lifecycle of a {@link StudioApplication}: PENDING until an admin approves or rejects it. */
public enum ApplicationStatus {
    PENDING,
    APPROVED,
    REJECTED
}
