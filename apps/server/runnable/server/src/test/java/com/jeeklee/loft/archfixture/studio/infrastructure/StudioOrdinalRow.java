package com.jeeklee.loft.archfixture.studio.infrastructure;

import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/** Violation: explicit ORDINAL. */
public class StudioOrdinalRow {
    @Enumerated(EnumType.ORDINAL)
    private StudioRow.Status status = StudioRow.Status.OPEN;

    public StudioRow.Status status() {
        return status;
    }
}
