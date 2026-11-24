package com.jeeklee.loft.studio.infrastructure.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Row of {@code loft.studio_floor}: an allocation floor (2 and up). Insert-only. */
@Entity
@Table(name = "studio_floor")
public class StudioFloorJpaEntity {

    @Id
    @Column(name = "number")
    private int number;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @SuppressWarnings("NullAway.Init") // JPA only
    protected StudioFloorJpaEntity() {}

    public StudioFloorJpaEntity(int number, Instant createdAt) {
        this.number = number;
        this.createdAt = createdAt;
    }

    public int number() {
        return number;
    }

    public Instant createdAt() {
        return createdAt;
    }
}
