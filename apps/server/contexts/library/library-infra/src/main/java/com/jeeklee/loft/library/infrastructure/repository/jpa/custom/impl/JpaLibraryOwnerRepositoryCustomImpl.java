package com.jeeklee.loft.library.infrastructure.repository.jpa.custom.impl;

import com.jeeklee.loft.library.infrastructure.repository.jpa.custom.JpaLibraryOwnerRepositoryCustom;
import jakarta.persistence.EntityManager;
import java.util.UUID;

public class JpaLibraryOwnerRepositoryCustomImpl implements JpaLibraryOwnerRepositoryCustom {
    private final EntityManager entityManager;

    public JpaLibraryOwnerRepositoryCustomImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public void lockOwner(UUID owner) {
        // PostgreSQL ON CONFLICT creates a lock row without replacing an existing owner.
        entityManager
                .createNativeQuery("insert into loft.library_owner(owner_id) values (?1) on conflict do nothing")
                .setParameter(1, owner.toString())
                .executeUpdate();
        // PostgreSQL row lock serializes collection snapshots, including account deletion.
        entityManager
                .createNativeQuery("select owner_id from loft.library_owner where owner_id=?1 for update")
                .setParameter(1, owner.toString())
                .getResultList();
    }
}
