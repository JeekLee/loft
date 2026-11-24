package com.jeeklee.loft.library.infrastructure.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "library_membership")
public class LibraryMembershipJpaEntity {
    @EmbeddedId
    private LibraryMembershipJpaKey id;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @SuppressWarnings("NullAway.Init")
    protected LibraryMembershipJpaEntity() {}

    public LibraryMembershipJpaEntity(LibraryMembershipJpaKey id, Instant createdAt) {
        this.id = id;
        this.createdAt = createdAt;
    }

    public LibraryMembershipJpaKey id() {
        return id;
    }

    public Instant createdAt() {
        return createdAt;
    }
}
