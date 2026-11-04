package dev.jeeklee.loft.archfixture.studio.infrastructure;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Transient;

/** Allowed: STRING, plus enum fields JPA does not persist (static, {@code @Transient}, {@code transient}). */
@Entity
public class StudioCompliantEntity {
    static final StudioRow.Status DEFAULT_STATUS = StudioRow.Status.OPEN;

    @Id
    private Long id = 0L;

    @Enumerated(EnumType.STRING)
    private StudioRow.Status status = DEFAULT_STATUS;

    @Transient
    private StudioRow.Status cachedStatus = DEFAULT_STATUS;

    private transient StudioRow.Status scratchStatus = DEFAULT_STATUS;

    public Long getId() {
        return id;
    }

    public StudioRow.Status status() {
        return status;
    }

    public StudioRow.Status cachedStatus() {
        return cachedStatus;
    }

    public StudioRow.Status scratchStatus() {
        return scratchStatus;
    }
}
