package com.jeeklee.loft.track.infrastructure.repository;

import com.jeeklee.loft.shared.setting.storage.ObjectRemovalQueue;
import com.jeeklee.loft.track.application.port.TrackAccounts;
import com.jeeklee.loft.track.application.repository.TrackRepository;
import com.jeeklee.loft.track.domain.model.common.MemberId;
import com.jeeklee.loft.track.domain.model.track.TrackId;
import com.jeeklee.loft.track.domain.model.track.UploadTrack;
import com.jeeklee.loft.track.infrastructure.entity.LibraryTrackJpaEntity;
import com.jeeklee.loft.track.infrastructure.entity.UploadTrackJpaEntity;
import com.jeeklee.loft.track.infrastructure.mapper.TrackEntityMapper;
import com.jeeklee.loft.track.infrastructure.repository.jpa.JpaLibraryOwnerRepository;
import com.jeeklee.loft.track.infrastructure.repository.jpa.JpaTrackRepository;
import jakarta.persistence.EntityManager;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** JPA adapter for {@link TrackRepository} over the joined upload tables and {@code loft.storage_object_removals}. */
@Repository
@RequiredArgsConstructor
class TrackRepositoryImpl implements TrackRepository {

    private final JpaTrackRepository jpaTrackRepository;
    private final EntityManager entityManager;
    private final ObjectRemovalQueue objectRemovalQueue;
    private final JpaLibraryOwnerRepository jpaLibraryOwnerRepository;
    private final TrackAccounts trackAccounts;

    @Override
    public long usedBytes(MemberId owner) {
        return jpaTrackRepository.sumStoredBytes(owner.uuid());
    }

    @Override
    public void add(UploadTrack upload) {
        trackAccounts.requireExisting(upload.owner().uuid());
        entityManager.persist(TrackEntityMapper.toEntity(upload));
        entityManager.flush();
        lockLibraryOwner(upload.owner().uuid());
        // The bag entry is part of the upload transaction: a committed upload is always visible in the bag.
        entityManager.persist(new LibraryTrackJpaEntity(
                UUID.randomUUID(), upload.owner().value(), upload.id().uuid(), upload.createdAt()));
        entityManager.flush();
    }

    @Override
    public Optional<UploadTrack> find(TrackId id) {
        return jpaTrackRepository.findById(id.uuid()).map(TrackEntityMapper::toDomain);
    }

    @Override
    public List<UploadTrack> byOwner(MemberId owner) {
        return jpaTrackRepository.findByOwnerNewestFirst(owner.uuid()).stream()
                .map(TrackEntityMapper::toDomain)
                .toList();
    }

    @Override
    public void update(UploadTrack upload) {
        trackAccounts.requireExisting(upload.owner().uuid());
        UploadTrackJpaEntity row = jpaTrackRepository
                .findById(upload.id().uuid())
                .orElseThrow(() -> new IllegalStateException("upload " + upload.id() + " is not stored"));
        row.apply(TrackEntityMapper.toEntity(upload));
        entityManager.flush();
    }

    @Override
    public void remove(TrackId id) {
        jpaTrackRepository.findById(id.uuid()).ifPresent(row -> {
            lockLibraryOwner(row.ownerId());
            jpaTrackRepository.delete(row);
        });
        entityManager.flush();
    }

    /** Upload mutations share the collection lock, so its collection snapshot cannot straddle a commit. */
    private void lockLibraryOwner(UUID owner) {
        jpaLibraryOwnerRepository.lockOwner(owner);
    }

    @Override
    public void queueObjectRemoval(Collection<String> keys) {
        objectRemovalQueue.queue(keys);
    }

    @Override
    public List<String> queuedObjectRemovals(int limit) {
        return objectRemovalQueue.queued(limit);
    }

    @Override
    public void dequeueObjectRemoval(String key) {
        objectRemovalQueue.dequeue(key);
    }
}
