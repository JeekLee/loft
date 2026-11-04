package dev.jeeklee.loft.archfixture.studio.infrastructure;

import jakarta.persistence.Enumerated;

/** Violation: bare {@code @Enumerated} defaults to ORDINAL. */
public class StudioDefaultRow {
    @Enumerated
    private StudioRow.Status status = StudioRow.Status.OPEN;

    public StudioRow.Status status() {
        return status;
    }
}
