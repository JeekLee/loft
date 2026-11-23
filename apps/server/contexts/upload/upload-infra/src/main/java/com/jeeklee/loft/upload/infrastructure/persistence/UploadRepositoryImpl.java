package com.jeeklee.loft.upload.infrastructure.persistence;

import com.jeeklee.loft.upload.application.repository.UploadRepository;
import com.jeeklee.loft.upload.domain.model.common.MemberId;
import com.jeeklee.loft.upload.domain.model.upload.Upload;
import com.jeeklee.loft.upload.domain.model.upload.UploadId;
import jakarta.persistence.EntityManager;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/** JPA adapter for {@link UploadRepository} over {@code loft.uploads} and {@code loft.upload_object_removals}. */
@Repository
class UploadRepositoryImpl implements UploadRepository {

    /** First key of the two-key advisory lock: "upload owner" (the second is the owner's hash). */
    static final int OWNER_LOCK_SPACE = 0x55504C01; // "UPL\1"

    private final JpaUploadRepository jpa;
    private final EntityManager entityManager;

    UploadRepositoryImpl(JpaUploadRepository jpa, EntityManager entityManager) {
        this.jpa = jpa;
        this.entityManager = entityManager;
    }

    /**
     * A transaction-scoped PostgreSQL advisory lock on the owner: one owner's writes run one after the other, so the
     * sum each of them checks is the committed one (200 MB quota). Released at commit or rollback.
     */
    @Override
    public void lockOwner(MemberId owner) {
        entityManager
                .createNativeQuery("select 1 from pg_advisory_xact_lock(?1, hashtext(?2))")
                .setParameter(1, OWNER_LOCK_SPACE)
                .setParameter(2, owner.value())
                .getSingleResult();
    }

    @Override
    public long usedBytes(MemberId owner) {
        return jpa.sumStoredBytes(owner.uuid());
    }

    @Override
    public void add(Upload upload) {
        entityManager.persist(UploadEntityMapper.toEntity(upload));
        entityManager.flush();
    }

    @Override
    public Optional<Upload> find(UploadId id) {
        return jpa.findById(id.uuid()).map(UploadEntityMapper::toDomain);
    }

    @Override
    public List<Upload> byOwner(MemberId owner) {
        return jpa.findByOwnerNewestFirst(owner.uuid()).stream()
                .map(UploadEntityMapper::toDomain)
                .toList();
    }

    @Override
    public void update(Upload upload) {
        UploadJpaEntity row = jpa.findById(upload.id().uuid())
                .orElseThrow(() -> new IllegalStateException("upload " + upload.id() + " is not stored"));
        row.apply(UploadEntityMapper.toEntity(upload));
        entityManager.flush();
    }

    @Override
    public void remove(UploadId id) {
        jpa.deleteById(id.uuid());
        entityManager.flush();
    }

    @Override
    public void queueObjectRemoval(Collection<String> keys) {
        for (String key : keys) {
            entityManager
                    .createNativeQuery("insert into loft.upload_object_removals (object_key) values (?1)"
                            + " on conflict (object_key) do nothing")
                    .setParameter(1, key)
                    .executeUpdate();
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<String> queuedObjectRemovals(int limit) {
        return entityManager
                .createNativeQuery(
                        "select object_key from loft.upload_object_removals order by queued_at, object_key limit ?1")
                .setParameter(1, limit)
                .getResultList();
    }

    @Override
    public void dequeueObjectRemoval(String key) {
        entityManager
                .createNativeQuery("delete from loft.upload_object_removals where object_key = ?1")
                .setParameter(1, key)
                .executeUpdate();
    }
}
