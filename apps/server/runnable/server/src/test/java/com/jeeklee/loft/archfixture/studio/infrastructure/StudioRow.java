package com.jeeklee.loft.archfixture.studio.infrastructure;

import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/** Enum persistence fixtures: only {@code STRING} is allowed. */
public class StudioRow {

    public enum Status {
        OPEN,
        LOCKED
    }

    /** Allowed. */
    @Enumerated(EnumType.STRING)
    private Status named = Status.OPEN;

    public Status named() {
        return named;
    }
}
