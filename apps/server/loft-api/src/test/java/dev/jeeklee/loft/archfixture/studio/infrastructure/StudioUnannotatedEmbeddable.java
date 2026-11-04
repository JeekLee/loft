package dev.jeeklee.loft.archfixture.studio.infrastructure;

import jakarta.persistence.Embeddable;

/** Violation: unannotated enum attribute in an embeddable. */
@Embeddable
public class StudioUnannotatedEmbeddable {
    private StudioRow.Status lockState = StudioRow.Status.OPEN;

    public StudioRow.Status lockState() {
        return lockState;
    }
}
