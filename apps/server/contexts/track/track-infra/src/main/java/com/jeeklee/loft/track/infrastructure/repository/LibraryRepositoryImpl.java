package com.jeeklee.loft.track.infrastructure.repository;

import com.jeeklee.loft.track.application.port.TrackAccounts;
import com.jeeklee.loft.track.application.repository.LibraryRepository;
import com.jeeklee.loft.track.domain.model.library.*;
import com.jeeklee.loft.track.domain.model.track.*;
import com.jeeklee.loft.track.infrastructure.entity.*;
import com.jeeklee.loft.track.infrastructure.mapper.LibraryEntityMapper;
import com.jeeklee.loft.track.infrastructure.mapper.TrackEntityMapper;
import com.jeeklee.loft.track.infrastructure.repository.jpa.JpaLibraryOwnerRepository;
import com.querydsl.core.types.Projections;
import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** Load-then-diff adapter: only changed rows are written, and DB FK cascades remain authoritative. */
@Repository
@RequiredArgsConstructor
class LibraryRepositoryImpl implements LibraryRepository {
    private final JPAQueryFactory JPAQueryFactory;
    private final EntityManager entityManager;
    private final TrackAccounts trackAccounts;
    private final JpaLibraryOwnerRepository jpaLibraryOwnerRepository;

    @Override
    public void lock(UUID owner) {
        lockForDeletion(owner);
        trackAccounts.requireExisting(owner);
    }

    @Override
    public void lockForDeletion(UUID owner) {
        jpaLibraryOwnerRepository.lockOwner(owner);
    }

    @Override
    public void deleteAccount(UUID owner) {
        var upload = QUploadTrackJpaEntity.uploadTrackJpaEntity;
        if (JPAQueryFactory.select(upload.id)
                        .from(upload)
                        .where(upload.ownerId.eq(owner))
                        .fetchFirst()
                != null)
            throw new IllegalStateException("Uploads must be removed through TrackService before collection cleanup");
        var sc = QSoundCloudTrackJpaEntity.soundCloudTrackJpaEntity;
        // Never bulk-delete uploads: their objects and playback events belong to TrackService.
        JPAQueryFactory.delete(sc).where(sc.ownerId.eq(owner)).execute();
        var item = QLibraryTrackJpaEntity.libraryTrackJpaEntity;
        var folder = QLibraryFolderJpaEntity.libraryFolderJpaEntity;
        var o = QLibraryOwnerJpaEntity.libraryOwnerJpaEntity;
        JPAQueryFactory.delete(item).where(item.ownerId.eq(owner.toString())).execute();
        // The existing deferred self-FK permits deleting the entire folder tree together.
        JPAQueryFactory.delete(folder)
                .where(folder.ownerId.eq(owner.toString()))
                .execute();
        JPAQueryFactory.delete(o).where(o.ownerId.eq(owner.toString())).execute();
    }

    @Override
    public Library load(UUID owner) {
        var f = QLibraryFolderJpaEntity.libraryFolderJpaEntity;
        var m = QLibraryMembershipJpaEntity.libraryMembershipJpaEntity;
        var i = QLibraryTrackJpaEntity.libraryTrackJpaEntity;
        var t = QTrackJpaEntity.trackJpaEntity;
        String key = owner.toString();
        // DTO projections avoid stale managed rows after bulk diff writes in the same transaction.
        var folders = JPAQueryFactory.select(Projections.constructor(
                        LibraryFolderJpaEntity.class, f.id, f.ownerId, f.parentId, f.name, f.depth, f.createdAt))
                .from(f)
                .where(f.ownerId.eq(key))
                .fetch()
                .stream()
                .map(LibraryEntityMapper::toDomain)
                .toList();
        Map<UUID, Map<UUID, Instant>> memberships = new HashMap<>();
        JPAQueryFactory.select(m.id.libraryTrackId, m.id.folderId, m.createdAt)
                .from(m)
                .join(i)
                .on(i.id.eq(m.id.libraryTrackId))
                .where(i.ownerId.eq(key))
                .fetch()
                .forEach(row -> memberships
                        .computeIfAbsent(
                                Objects.requireNonNull(row.get(m.id.libraryTrackId)), ignored -> new HashMap<>())
                        .put(
                                Objects.requireNonNull(row.get(m.id.folderId)),
                                Objects.requireNonNull(row.get(m.createdAt))));
        Map<TrackId, Track> tracks = new HashMap<>();
        JPAQueryFactory.selectFrom(t).where(t.ownerId.eq(owner)).fetch().forEach(row -> {
            Track track = TrackEntityMapper.toDomain(row);
            tracks.put(track.id(), track);
        });
        var items = JPAQueryFactory.select(
                        Projections.constructor(LibraryTrackJpaEntity.class, i.id, i.ownerId, i.trackId, i.createdAt))
                .from(i)
                .where(i.ownerId.eq(key))
                .fetch()
                .stream()
                .map(row -> LibraryEntityMapper.toDomain(
                        row,
                        Objects.requireNonNull(tracks.get(TrackId.of(row.trackId()))),
                        memberships.getOrDefault(row.id(), Map.of())))
                .toList();
        return new Library(folders, items);
    }

    @Override
    public void save(UUID owner, Library before, Library after) {
        if (before.equals(after)) return;
        String key = owner.toString();
        var f = QLibraryFolderJpaEntity.libraryFolderJpaEntity;
        var i = QLibraryTrackJpaEntity.libraryTrackJpaEntity;
        var m = QLibraryMembershipJpaEntity.libraryMembershipJpaEntity;
        Map<UUID, LibraryFolder> oldFolders = new HashMap<>(), nextFolders = new HashMap<>();
        before.folders().forEach(row -> oldFolders.put(row.id(), row));
        after.folders().forEach(row -> nextFolders.put(row.id(), row));
        Map<UUID, LibraryEntry> oldItems = new HashMap<>(), nextItems = new HashMap<>();
        before.items().forEach(row -> oldItems.put(row.id(), row));
        after.items().forEach(row -> nextItems.put(row.id(), row));
        oldItems.keySet().stream()
                .filter(id -> !nextItems.containsKey(id))
                .forEach(id -> JPAQueryFactory.delete(i)
                        .where(i.id.eq(id), i.ownerId.eq(key))
                        .execute());
        oldItems.values().stream()
                .filter(row -> !nextItems.containsKey(row.id()) && row.track() instanceof SoundCloudTrack)
                .forEach(row -> entityManager.remove(entityManager.getReference(
                        SoundCloudTrackJpaEntity.class, row.track().id().uuid())));
        entityManager.flush();
        oldFolders.keySet().stream()
                .filter(id -> !nextFolders.containsKey(id))
                .forEach(id -> JPAQueryFactory.delete(f)
                        .where(f.id.eq(id), f.ownerId.eq(key))
                        .execute());
        // Flush inserts before updates; scalar parent IDs preserve the deferred self-FK without ORM cascades.
        List<LibraryFolderJpaEntity> insertedFolders = after.folders().stream()
                .filter(row -> !oldFolders.containsKey(row.id()))
                .map(row -> LibraryEntityMapper.toEntity(owner, row, after.depth(row.id())))
                .toList();
        insert(insertedFolders);
        for (LibraryFolder folder : after.folders()) {
            LibraryFolder old = oldFolders.get(folder.id());
            int depth = after.depth(folder.id());
            if (old != null && (!old.equals(folder) || before.depth(folder.id()) != depth))
                JPAQueryFactory.update(f)
                        .set(f.parentId, folder.parentId())
                        .set(f.name, folder.name())
                        .set(f.depth, depth)
                        .where(f.id.eq(folder.id()), f.ownerId.eq(key))
                        .execute();
        }
        for (LibraryEntry item : after.items()) {
            LibraryEntry old = oldItems.get(item.id());
            if (item.track() instanceof SoundCloudTrack sc
                    && (old == null || !old.track().equals(sc))) {
                SoundCloudTrackJpaEntity changed = TrackEntityMapper.toEntity(sc);
                if (old == null) entityManager.persist(changed);
                else
                    Objects.requireNonNull(entityManager.find(
                                    SoundCloudTrackJpaEntity.class, sc.id().uuid()))
                            .apply(changed);
            }
        }
        // Track rows must exist before the bag FK; deleted bag rows were flushed before any replacement.
        entityManager.flush();
        insert(after.items().stream()
                .filter(row -> !oldItems.containsKey(row.id()))
                .map(row -> LibraryEntityMapper.toEntity(owner, row))
                .toList());
        List<LibraryMembershipJpaEntity> insertedMemberships = new ArrayList<>();
        for (LibraryEntry item : after.items()) {
            LibraryEntry old = oldItems.get(item.id());
            Map<UUID, Instant> previous = old == null ? Map.of() : old.memberships();
            previous.keySet().stream()
                    .filter(folder -> !item.memberships().containsKey(folder) && nextFolders.containsKey(folder))
                    .forEach(folder -> JPAQueryFactory.delete(m)
                            .where(m.id.libraryTrackId.eq(item.id()), m.id.folderId.eq(folder))
                            .execute());
            item.memberships().forEach((folder, at) -> {
                Instant earlier = previous.get(folder);
                if (earlier == null)
                    insertedMemberships.add(
                            new LibraryMembershipJpaEntity(new LibraryMembershipJpaKey(item.id(), folder), at));
            });
        }
        // Execute membership deletes before inserts, including a remove/re-add within one transaction.
        insert(insertedMemberships);
        for (LibraryEntry item : after.items()) {
            LibraryEntry old = oldItems.get(item.id());
            if (old == null) continue;
            item.memberships().forEach((folder, at) -> {
                Instant earlier = old.memberships().get(folder);
                if (earlier != null && !earlier.equals(at))
                    JPAQueryFactory.update(m)
                            .set(m.createdAt, at)
                            .where(m.id.libraryTrackId.eq(item.id()), m.id.folderId.eq(folder))
                            .execute();
            });
        }
    }

    private void insert(List<?> rows) {
        rows.forEach(entityManager::persist);
        entityManager.flush();
        // These rows are scalar persistence records, not an ORM graph; bulk DML and re-adds must see the database.
        rows.forEach(entityManager::detach);
    }
}
