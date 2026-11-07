package com.jeeklee.loft.library.infrastructure.persistence;

import com.jeeklee.loft.library.application.repository.LibraryRepository;
import com.jeeklee.loft.library.domain.model.*;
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
                            memberships.getOrDefault(id, Map.of()));
                },
                key);
        return new Library(folders, items);
    }

    @Override
    public void save(UUID owner, Library library) {
        String key = owner.toString();
        jdbc.update("DELETE FROM loft.library_item WHERE owner_id=?", key);
        jdbc.update("DELETE FROM loft.library_folder WHERE owner_id=?", key);
        List<Object[]> folders = new ArrayList<>();
        for (var f : library.folders())
            folders.add(new Object[] {
                f.id(), key, f.parentId(), f.name(), library.depth(f.id()), Timestamp.from(f.createdAt())
            });
        jdbc.batchUpdate(
                "INSERT INTO loft.library_folder(id,owner_id,parent_id,name,depth,created_at) VALUES (?,?,?,?,?,?)",
                folders);
        List<Object[]> items = new ArrayList<>(), memberships = new ArrayList<>();
        for (var i : library.items()) {
            items.add(new Object[] {
                i.id(),
                key,
                i.source().name(),
                i.uploadId(),
                i.trackId(),
                i.url(),
                i.title(),
                i.artist(),
                i.durationMs(),
                i.artworkUrl(),
                i.playable(),
                Timestamp.from(i.addedAt())
            });
            i.memberships().forEach((folder, at) -> memberships.add(new Object[] {i.id(), folder, Timestamp.from(at)}));
        }
        jdbc.batchUpdate(
                "INSERT INTO loft.library_item(id,owner_id,source,upload_id,track_id,url,title,artist,duration_ms,artwork_url,playable,created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                items);
        jdbc.batchUpdate(
                "INSERT INTO loft.library_membership(item_id,folder_id,created_at) VALUES (?,?,?)", memberships);
    }

    private static @Nullable UUID uuid(@Nullable String s) {
        return s == null ? null : UUID.fromString(s);
    }

    private static Instant time(ResultSet r, String column) throws SQLException {
        return Objects.requireNonNull(r.getTimestamp(column)).toInstant();
    }
}
