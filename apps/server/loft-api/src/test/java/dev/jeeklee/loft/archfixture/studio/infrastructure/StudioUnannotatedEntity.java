package dev.jeeklee.loft.archfixture.studio.infrastructure;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** Violation: an enum attribute without {@code @Enumerated} is persisted as ORDINAL by JPA. */
@Entity
public class StudioUnannotatedEntity {
    @Id
    private Long id = 0L;

    private StudioRow.Status status = StudioRow.Status.OPEN;

    public Long getId() {
        return id;
    }

    public StudioRow.Status status() {
        return status;
    }
}
