package com.jeeklee.loft.library.infrastructure.repository;

import com.jeeklee.loft.library.application.port.LibraryAccounts;
import com.jeeklee.loft.library.application.repository.TrackRepository;
import com.jeeklee.loft.library.domain.model.common.MemberId;
import com.jeeklee.loft.library.domain.model.track.TrackId;
import com.jeeklee.loft.library.domain.model.track.UploadTrack;
import com.jeeklee.loft.library.infrastructure.entity.UploadTrackJpaEntity;
import com.jeeklee.loft.library.infrastructure.mapper.TrackEntityMapper;
import com.jeeklee.loft.library.infrastructure.repository.jpa.JpaTrackRepository;
import com.jeeklee.loft.shared.storage.ObjectRemovalQueue;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** JPA adapter for {@link TrackRepository} over the joined upload tables and {@code loft.storage_object_removals}. */
@Repository
class TrackRepositoryImpl implements TrackRepository {

    /** First key of the two-key advisory lock: "upload owner" (the second is the owner's hash). */
    static final int OWNER_LOCK_SPACE = 0x55504C01; // "UPL\1"

    private final ObjectRemovalQueue removals;
    private final JpaTrackRepository jpa;
    private final EntityManager entityManager;
    private final JdbcTemplate jdbc;
    private final LibraryAccounts accounts;

    TrackRepositoryImpl(
            JpaTrackRepository jpa,
            EntityManager entityManager,
            ObjectRemovalQueue removals,
            JdbcTemplate jdbc,
            LibraryAccounts accounts) {
        this.jdbc = jdbc;
        this.accounts = accounts;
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
    public void add(UploadTrack upload) {
        accounts.requireExisting(upload.owner().uuid());
        entityManager.persist(TrackEntityMapper.toEntity(upload));
        entityManager.flush();
        lockLibraryOwner(upload.owner().uuid());
        // The bag entry is part of the upload transaction: a committed upload is always visible in the bag.
        jdbc.update(
                "insert into loft.library_tracks(id,owner_id,track_id,created_at) values (?,?,?,?)",
                UUID.randomUUID(),
                upload.owner().value(),
                upload.id().uuid(),
                Timestamp.from(upload.createdAt()));
    }

    @Override
    public Optional<UploadTrack> find(TrackId id) {
        return jpa.findById(id.uuid()).map(TrackEntityMapper::toDomain);
    }

    @Override
    public List<UploadTrack> byOwner(MemberId owner) {
        return jpa.findByOwnerNewestFirst(owner.uuid()).stream()
                .map(TrackEntityMapper::toDomain)
                .toList();
    }

    @Override
    public void update(UploadTrack upload) {
        accounts.requireExisting(upload.owner().uuid());
        UploadTrackJpaEntity row = jpa.findById(upload.id().uuid())
                .orElseThrow(() -> new IllegalStateException("upload " + upload.id() + " is not stored"));
        row.apply(TrackEntityMapper.toEntity(upload));
        entityManager.flush();
    }

    @Override
    public void remove(TrackId id) {
        jpa.findById(id.uuid()).ifPresent(row -> {
            lockLibraryOwner(row.ownerId());
            jpa.delete(row);
        });
        entityManager.flush();
    }

    /** Upload mutations share the collection lock, so its JDBC/JPA snapshot cannot straddle a commit. */
    private void lockLibraryOwner(UUID owner) {
        jdbc.update("insert into loft.library_owner(owner_id) values (?) on conflict do nothing", owner.toString());
        jdbc.queryForList("select owner_id from loft.library_owner where owner_id=? for update", owner.toString());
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
