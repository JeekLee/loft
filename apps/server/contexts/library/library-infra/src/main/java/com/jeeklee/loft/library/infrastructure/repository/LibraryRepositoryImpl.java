package com.jeeklee.loft.library.infrastructure.repository;

import com.jeeklee.loft.library.application.port.LibraryAccounts;
import com.jeeklee.loft.library.application.repository.LibraryRepository;
import com.jeeklee.loft.library.domain.model.common.MemberId;
import com.jeeklee.loft.library.domain.model.library.*;
import com.jeeklee.loft.library.domain.model.track.*;
import com.jeeklee.loft.library.infrastructure.entity.SoundCloudTrackJpaEntity;
import com.jeeklee.loft.library.infrastructure.entity.TrackJpaEntity;
import com.jeeklee.loft.library.infrastructure.mapper.TrackEntityMapper;
import jakarta.persistence.EntityManager;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** JDBC persists the collection's three tables without exposing persistence types to the domain. */
@Repository
class LibraryRepositoryImpl implements LibraryRepository {
    private final JdbcTemplate jdbc;
    private final LibraryAccounts accounts;

    private final EntityManager entityManager;

    LibraryRepositoryImpl(JdbcTemplate jdbc, EntityManager entityManager, LibraryAccounts accounts) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.entityManager = entityManager;
    }

    @Override
    public void lock(UUID owner) {
        lockForDeletion(owner);
        accounts.requireExisting(owner);
    }

    @Override
    public void lockForDeletion(UUID owner) {
        jdbc.update("INSERT INTO loft.library_owner(owner_id) VALUES (?) ON CONFLICT DO NOTHING", owner.toString());
        jdbc.queryForList("SELECT owner_id FROM loft.library_owner WHERE owner_id=? FOR UPDATE", owner.toString());
    }

    @Override
    public void deleteAccount(UUID owner) {
        if (!jdbc.queryForList("SELECT id FROM loft.tracks WHERE owner_id=? AND kind='UPLOAD'", owner)
                .isEmpty()) {
            throw new IllegalStateException("Uploads must be removed through TrackService before collection cleanup");
        }
        // Never bulk-delete uploads: their objects and playback events belong to TrackService.
        jdbc.update("DELETE FROM loft.tracks WHERE owner_id=? AND kind='SOUNDCLOUD'", owner);
        jdbc.update("DELETE FROM loft.library_tracks WHERE owner_id=?", owner.toString());
        // The self-referencing folder FK is deferred; deleting the whole tree is atomic.
        jdbc.update("DELETE FROM loft.library_folder WHERE owner_id=?", owner.toString());
        jdbc.update("DELETE FROM loft.library_owner WHERE owner_id=?", owner.toString());
    }

    @Override
    public Library load(UUID owner) {
        String key = owner.toString();
        List<LibraryFolder> folders = jdbc.query(
                "SELECT * FROM loft.library_folder WHERE owner_id=?",
                (r, n) -> new LibraryFolder(
                        UUID.fromString(r.getString("id")),
                        uuid(r.getString("parent_id")),
                        r.getString("name"),
                        time(r, "created_at")),
                key);
        Map<UUID, Map<UUID, Instant>> memberships = new HashMap<>();
        jdbc.query(
                "SELECT m.* FROM loft.library_membership m JOIN loft.library_tracks i ON i.id=m.library_track_id WHERE i.owner_id=?",
                (org.springframework.jdbc.core.RowCallbackHandler) r -> {
                    UUID id = UUID.fromString(r.getString("library_track_id"));
                    memberships
                            .computeIfAbsent(id, k -> new HashMap<>())
                            .put(UUID.fromString(r.getString("folder_id")), time(r, "created_at"));
                },
                key);
        Map<TrackId, Track> tracks = new HashMap<>();
        entityManager
                .createQuery("select t from TrackJpaEntity t where t.ownerId = :owner", TrackJpaEntity.class)
                .setParameter("owner", owner)
                .getResultList()
                .forEach(row -> {
                    Track track = TrackEntityMapper.toDomain(row);
                    tracks.put(track.id(), track);
                });
        List<LibraryEntry> items = jdbc.query(
                "SELECT * FROM loft.library_tracks WHERE owner_id=?",
                (r, n) -> {
                    UUID id = UUID.fromString(r.getString("id"));
                    TrackId track = TrackId.of(UUID.fromString(r.getString("track_id")));
                    return new LibraryEntry(
                            new LibraryTrack(
                                    LibraryTrackId.of(id),
                                    MemberId.of(owner),
                                    track,
                                    time(r, "created_at"),
                                    memberships.getOrDefault(id, Map.of())),
                            Objects.requireNonNull(tracks.get(track)));
                },
                key);
        return new Library(folders, items);
    }

    @Override
    public void save(UUID owner, Library before, Library after) {
        if (before.equals(after)) return;
        String key = owner.toString();
        Map<UUID, LibraryFolder> oldFolders = new HashMap<>(), nextFolders = new HashMap<>();
        before.folders().forEach(f -> oldFolders.put(f.id(), f));
        after.folders().forEach(f -> nextFolders.put(f.id(), f));
        Map<UUID, LibraryEntry> oldItems = new HashMap<>(), nextItems = new HashMap<>();
        before.items().forEach(i -> oldItems.put(i.id(), i));
        after.items().forEach(i -> nextItems.put(i.id(), i));

        List<Object[]> deletedItems = new ArrayList<>(), deletedFolders = new ArrayList<>();
        oldItems.keySet().stream()
                .filter(id -> !nextItems.containsKey(id))
                .forEach(id -> deletedItems.add(new Object[] {id, key}));
        oldFolders.keySet().stream()
                .filter(id -> !nextFolders.containsKey(id))
                .forEach(id -> deletedFolders.add(new Object[] {id, key}));
        // Cascades remove only memberships whose item/folder actually disappeared.
        jdbc.batchUpdate("DELETE FROM loft.library_tracks WHERE id=? AND owner_id=?", deletedItems);
        oldItems.values().stream()
                .filter(i -> !nextItems.containsKey(i.id()) && i.track() instanceof SoundCloudTrack)
                .forEach(i -> entityManager.remove(entityManager.getReference(
                        SoundCloudTrackJpaEntity.class, i.track().id().uuid())));
        entityManager.flush();
        jdbc.batchUpdate("DELETE FROM loft.library_folder WHERE id=? AND owner_id=?", deletedFolders);

        List<Object[]> insertedFolders = new ArrayList<>(), changedFolders = new ArrayList<>();
        for (LibraryFolder folder : after.folders()) {
            LibraryFolder old = oldFolders.get(folder.id());
            int depth = after.depth(folder.id());
            if (old == null) {
                insertedFolders.add(new Object[] {
                    folder.id(), key, folder.parentId(), folder.name(), depth, Timestamp.from(folder.createdAt())
                });
            } else if (!old.equals(folder) || before.depth(folder.id()) != depth) {
                changedFolders.add(new Object[] {folder.parentId(), folder.name(), depth, folder.id(), key});
            }
        }
        jdbc.batchUpdate(
                "INSERT INTO loft.library_folder(id,owner_id,parent_id,name,depth,created_at) VALUES (?,?,?,?,?,?)",
                insertedFolders);
        jdbc.batchUpdate(
                "UPDATE loft.library_folder SET parent_id=?,name=?,depth=? WHERE id=? AND owner_id=?", changedFolders);

        List<Object[]> insertedItems = new ArrayList<>();
        List<Object[]> insertedMemberships = new ArrayList<>(),
                changedMemberships = new ArrayList<>(),
                deletedMemberships = new ArrayList<>();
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
            if (old == null) {
                insertedItems.add(
                        new Object[] {item.id(), key, item.saved().track().uuid(), Timestamp.from(item.addedAt())});
            }
            Map<UUID, Instant> previous = old == null ? Map.of() : old.memberships();
            item.memberships().forEach((folder, at) -> {
                Instant earlier = previous.get(folder);
                if (earlier == null) insertedMemberships.add(new Object[] {item.id(), folder, Timestamp.from(at)});
                else if (!earlier.equals(at))
                    changedMemberships.add(new Object[] {Timestamp.from(at), item.id(), folder});
            });
            previous.keySet().stream()
                    .filter(folder -> !item.memberships().containsKey(folder) && nextFolders.containsKey(folder))
                    .forEach(folder -> deletedMemberships.add(new Object[] {item.id(), folder}));
        }
        // JPA Track inserts must reach the database before JDBC writes their foreign keys.
        entityManager.flush();
        jdbc.batchUpdate(
                "INSERT INTO loft.library_tracks(id,owner_id,track_id,created_at) VALUES (?,?,?,?)", insertedItems);
        jdbc.batchUpdate(
                "DELETE FROM loft.library_membership WHERE library_track_id=? AND folder_id=?", deletedMemberships);
        jdbc.batchUpdate(
                "INSERT INTO loft.library_membership(library_track_id,folder_id,created_at) VALUES (?,?,?)",
                insertedMemberships);
        jdbc.batchUpdate(
                "UPDATE loft.library_membership SET created_at=? WHERE library_track_id=? AND folder_id=?",
                changedMemberships);
    }

    private static @Nullable UUID uuid(@Nullable String s) {
        return s == null ? null : UUID.fromString(s);
    }

    private static Instant time(ResultSet r, String column) throws SQLException {
        return Objects.requireNonNull(r.getTimestamp(column)).toInstant();
    }
}
