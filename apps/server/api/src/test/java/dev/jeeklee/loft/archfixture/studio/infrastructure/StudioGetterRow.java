package dev.jeeklee.loft.archfixture.studio.infrastructure;

import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/** Violation: ORDINAL on a property-access getter. */
public class StudioGetterRow {
    private StudioRow.Status status = StudioRow.Status.OPEN;

    @Enumerated(EnumType.ORDINAL)
    public StudioRow.Status getStatus() {
        return status;
    }
}
