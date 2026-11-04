package com.jeeklee.loft.studio.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Row of {@code loft.studio_floor}: an allocation floor (2 and up). Insert-only. */
@Entity
@Table(name = "studio_floor")
class StudioFloorJpaEntity {

    @Id
    @Column(name = "number")
    private int number;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @SuppressWarnings("NullAway.Init") // JPA only
    protected StudioFloorJpaEntity() {}

    StudioFloorJpaEntity(int number, Instant createdAt) {
        this.number = number;
        this.createdAt = createdAt;
    }

    int number() {
        return number;
    }

    Instant createdAt() {
        return createdAt;
    }
}
