package com.jeeklee.loft.library.infrastructure.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "library_owner")
public class LibraryOwnerJpaEntity {
    @Id
    @Column(name = "owner_id", nullable = false, length = 36)
    private String ownerId;

    @SuppressWarnings("NullAway.Init")
    protected LibraryOwnerJpaEntity() {}

    public LibraryOwnerJpaEntity(String ownerId) {
        this.ownerId = ownerId;
    }

    public String ownerId() {
        return ownerId;
    }
}
