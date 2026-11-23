package com.jeeklee.loft.library.infrastructure.persistence;

import com.jeeklee.loft.library.application.repository.TrackRepository;
import com.jeeklee.loft.library.domain.model.common.MemberId;
import com.jeeklee.loft.library.domain.model.track.Track;
import com.jeeklee.loft.library.domain.model.track.TrackId;
import com.jeeklee.loft.shared.storage.ObjectRemovalQueue;
import jakarta.persistence.EntityManager;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/** JPA adapter for {@link TrackRepository} over {@code loft.library_tracks} and {@code loft.storage_object_removals}. */
@Repository
class TrackRepositoryImpl implements TrackRepository {

    /** First key of the two-key advisory lock: "upload owner" (the second is the owner's hash). */
    static final int OWNER_LOCK_SPACE = 0x55504C01; // "UPL\1"

    private final ObjectRemovalQueue removals;
    private final JpaTrackRepository jpa;
    private final EntityManager entityManager;

    TrackRepositoryImpl(JpaTrackRepository jpa, EntityManager entityManager, ObjectRemovalQueue removals) {
        this.removals = removals;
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
    public void add(Track upload) {
        entityManager.persist(TrackEntityMapper.toEntity(upload));
        entityManager.flush();
    }

    @Override
    public Optional<Track> find(TrackId id) {
        return jpa.findById(id.uuid()).map(TrackEntityMapper::toDomain);
    }

    @Override
    public List<Track> byOwner(MemberId owner) {
        return jpa.findByOwnerNewestFirst(owner.uuid()).stream()
                .map(TrackEntityMapper::toDomain)
                .toList();
    }

    @Override
    public void update(Track upload) {
        TrackJpaEntity row = jpa.findById(upload.id().uuid())
                .orElseThrow(() -> new IllegalStateException("upload " + upload.id() + " is not stored"));
        row.apply(TrackEntityMapper.toEntity(upload));
        entityManager.flush();
    }

    @Override
    public void remove(TrackId id) {
        jpa.deleteById(id.uuid());
        entityManager.flush();
    }

    @Override
    public void queueObjectRemoval(Collection<String> keys) {
        removals.queue(keys);
    }

    @Override
    public List<String> queuedObjectRemovals(int limit) {
        return removals.queued(limit);
    }

    @Override
    public void dequeueObjectRemoval(String key) {
        removals.dequeue(key);
    }
}
