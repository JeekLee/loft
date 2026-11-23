package com.jeeklee.loft.library.infrastructure.persistence;

import com.jeeklee.loft.library.domain.model.library.Library;
import com.jeeklee.loft.library.domain.model.library.LibraryFolder;
import com.jeeklee.loft.library.domain.model.library.LibraryItem;

import com.jeeklee.loft.library.application.repository.LibraryRepository;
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

    LibraryRepositoryImpl(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void lock(UUID owner) {
        jdbc.update("INSERT INTO loft.library_owner(owner_id) VALUES (?) ON CONFLICT DO NOTHING", owner.toString());
        jdbc.queryForList("SELECT owner_id FROM loft.library_owner WHERE owner_id=? FOR UPDATE", owner.toString());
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
                "SELECT m.* FROM loft.library_membership m JOIN loft.library_item i ON i.id=m.item_id WHERE i.owner_id=?",
                (org.springframework.jdbc.core.RowCallbackHandler) r -> {
                    UUID id = UUID.fromString(r.getString("item_id"));
                    memberships
                            .computeIfAbsent(id, k -> new HashMap<>())
                            .put(UUID.fromString(r.getString("folder_id")), time(r, "created_at"));
                },
                key);
        List<LibraryItem> items = jdbc.query(
                "SELECT * FROM loft.library_item WHERE owner_id=?",
                (r, n) -> {
                    UUID id = UUID.fromString(r.getString("id"));
                    return new LibraryItem(
                            id,
                            LibraryItem.Source.valueOf(r.getString("source")),
                            uuid(r.getString("upload_id")),
                            r.getString("track_id"),
                            r.getString("url"),
                            r.getString("title"),
                            r.getString("artist"),
                            r.getInt("duration_ms"),
                            r.getString("artwork_url"),
                            r.getBoolean("playable"),
                            time(r, "created_at"),
                            memberships.getOrDefault(id, Map.of()),
                            r.getLong("refresh_revision"));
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
        Map<UUID, LibraryItem> oldItems = new HashMap<>(), nextItems = new HashMap<>();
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
        jdbc.batchUpdate("DELETE FROM loft.library_item WHERE id=? AND owner_id=?", deletedItems);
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

        List<Object[]> insertedItems = new ArrayList<>(), changedItems = new ArrayList<>();
        List<Object[]> insertedMemberships = new ArrayList<>(),
                changedMemberships = new ArrayList<>(),
                deletedMemberships = new ArrayList<>();
        for (LibraryItem item : after.items()) {
            LibraryItem old = oldItems.get(item.id());
            if (old == null) {
                insertedItems.add(new Object[] {
                    item.id(),
                    key,
                    item.source().name(),
                    item.uploadId(),
                    item.trackId(),
                    item.url(),
                    item.title(),
                    item.artist(),
                    item.durationMs(),
                    item.artworkUrl(),
                    item.playable(),
                    Timestamp.from(item.addedAt()),
                    item.refreshRevision()
                });
            } else if (!old.withMemberships(Map.of()).equals(item.withMemberships(Map.of()))) {
                changedItems.add(new Object[] {
                    item.source().name(),
                    item.uploadId(),
                    item.trackId(),
                    item.url(),
                    item.title(),
                    item.artist(),
                    item.durationMs(),
                    item.artworkUrl(),
                    item.playable(),
                    Timestamp.from(item.addedAt()),
                    item.refreshRevision(),
                    item.id(),
                    key
                });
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
        jdbc.batchUpdate(
                "INSERT INTO loft.library_item(id,owner_id,source,upload_id,track_id,url,title,artist,duration_ms,artwork_url,playable,created_at,refresh_revision) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                insertedItems);
        jdbc.batchUpdate(
                "UPDATE loft.library_item SET source=?,upload_id=?,track_id=?,url=?,title=?,artist=?,duration_ms=?,artwork_url=?,playable=?,created_at=?,refresh_revision=? WHERE id=? AND owner_id=?",
                changedItems);
        jdbc.batchUpdate("DELETE FROM loft.library_membership WHERE item_id=? AND folder_id=?", deletedMemberships);
        jdbc.batchUpdate(
                "INSERT INTO loft.library_membership(item_id,folder_id,created_at) VALUES (?,?,?)",
                insertedMemberships);
        jdbc.batchUpdate(
                "UPDATE loft.library_membership SET created_at=? WHERE item_id=? AND folder_id=?", changedMemberships);
    }

    private static @Nullable UUID uuid(@Nullable String s) {
        return s == null ? null : UUID.fromString(s);
    }

    private static Instant time(ResultSet r, String column) throws SQLException {
        return Objects.requireNonNull(r.getTimestamp(column)).toInstant();
    }
}
