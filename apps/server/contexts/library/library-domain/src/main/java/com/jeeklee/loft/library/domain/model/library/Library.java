package com.jeeklee.loft.library.domain.model.library;

import static com.jeeklee.loft.library.domain.exception.LibraryErrorCode.*;

import com.jeeklee.loft.library.domain.exception.LibraryErrorCode;
import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.Instant;
import java.util.*;
import org.jspecify.annotations.Nullable;

/** One owner's collection. Every mutation runs under the repository's owner lock. */
@CheckReturnValue
public record Library(List<LibraryFolder> folders, List<LibraryItem> items) {
    public static final int MAX_ITEMS = 1000, MAX_FOLDERS = 200, MAX_DEPTH = 10, FOLDER_NAME_MAX = 40;

    public Library {
        folders = List.copyOf(folders);
        items = List.copyOf(items);
    }

    public LibraryFolder folder(UUID id) {
        return folders.stream()
                .filter(f -> f.id().equals(id))
                .findFirst()
                .orElseThrow(() -> ExceptionCreator.create(NOT_FOUND));
    }

    public LibraryItem item(UUID id) {
        return items.stream()
                .filter(i -> i.id().equals(id))
                .findFirst()
                .orElseThrow(() -> ExceptionCreator.create(NOT_FOUND));
    }

    public static String name(String raw) {
        String n = raw.strip();
        int size = n.codePointCount(0, n.length());
        if (size < 1
                || size > FOLDER_NAME_MAX
                || n.codePoints()
                        .anyMatch(c ->
                                c == 10 || c == 11 || c == 12 || c == 13 || c == 0x85 || c == 0x2028 || c == 0x2029))
            throw ExceptionCreator.create(INVALID_NAME);
        return n;
    }

    public static void duration(int ms) {
        if (ms < 1000 || ms > 1200000) throw ExceptionCreator.create(INVALID_DURATION);
    }

    private void unique(String name, @Nullable UUID parent, @Nullable UUID except) {
        if (folders.stream()
                .anyMatch(f -> Objects.equals(f.parentId(), parent) && f.name().equals(name) && !f.id().equals(except)))
            throw ExceptionCreator.create(DUPLICATE_NAME);
    }

    public int depth(@Nullable UUID id) {
        return id == null ? 0 : 1 + depth(folder(id).parentId());
    }

    public Library createFolder(UUID id, String raw, @Nullable UUID parent, Instant now) {
        String n = name(raw);
        int depth = depth(parent) + 1;
        if (depth > MAX_DEPTH) throw ExceptionCreator.create(LibraryErrorCode.MAX_DEPTH);
        if (folders.size() >= MAX_FOLDERS) throw ExceptionCreator.create(LibraryErrorCode.MAX_FOLDERS);
        unique(n, parent, null);
        List<LibraryFolder> next = new ArrayList<>(folders);
        next.add(new LibraryFolder(id, parent, n, now));
        return new Library(next, items);
    }

    public Library rename(UUID id, String raw) {
        LibraryFolder f = folder(id);
        String n = name(raw);
        unique(n, f.parentId(), id);
        return replaceFolder(new LibraryFolder(id, f.parentId(), n, f.createdAt()));
    }

    private boolean descendant(UUID id, UUID ancestor) {
        UUID cursor = id;
        while (true) {
            if (cursor.equals(ancestor)) return true;
            UUID parent = folder(cursor).parentId();
            if (parent == null) return false;
            cursor = parent;
        }
    }

    public Library move(UUID id, @Nullable UUID parent) {
        LibraryFolder f = folder(id);
        if (parent != null && descendant(parent, id)) throw ExceptionCreator.create(CYCLE);
        int targetDepth = depth(parent) + 1;
        int oldDepth = depth(id);
        int deepest = folders.stream()
                .filter(x -> descendant(x.id(), id))
                .mapToInt(x -> depth(x.id()))
                .max()
                .orElse(oldDepth);
        if (deepest - oldDepth + targetDepth > MAX_DEPTH) throw ExceptionCreator.create(LibraryErrorCode.MAX_DEPTH);
        unique(f.name(), parent, id);
        return replaceFolder(new LibraryFolder(id, parent, f.name(), f.createdAt()));
    }

    private Library replaceFolder(LibraryFolder next) {
        return new Library(
                folders.stream().map(f -> f.id().equals(next.id()) ? next : f).toList(), items);
    }

    public Library deleteFolder(UUID id) {
        var unused = folder(id);
        Set<UUID> deleted = new HashSet<>();
        folders.stream().filter(f -> descendant(f.id(), id)).forEach(f -> deleted.add(f.id()));
        return new Library(
                folders.stream().filter(f -> !deleted.contains(f.id())).toList(),
                items.stream()
                        .map(i -> {
                            Map<UUID, Instant> m = new HashMap<>(i.memberships());
                            deleted.forEach(m::remove);
                            return i.withMemberships(m);
                        })
                        .toList());
    }

    public Map<UUID, Instant> memberships(LibraryItem item, Collection<UUID> ids, boolean union, Instant now) {
        ids.forEach(id -> {
            var unused = folder(id);
        });
        Map<UUID, Instant> next = new HashMap<>();
        if (union) next.putAll(item.memberships());
        for (UUID id : ids) next.put(id, item.memberships().getOrDefault(id, now));
        return next;
    }

    public Library saveSoundCloud(LibraryItem incoming, Collection<UUID> folderIds, Instant now) {
        duration(incoming.durationMs());
        LibraryItem old = items.stream()
                .filter(i ->
                        Objects.equals(i.trackId(), incoming.trackId()) && i.source() == LibraryItem.Source.SOUNDCLOUD)
                .findFirst()
                .orElse(null);
        if (old == null && items.size() >= MAX_ITEMS) throw ExceptionCreator.create(LibraryErrorCode.MAX_ITEMS);
        LibraryItem saved = new LibraryItem(
                old == null ? incoming.id() : old.id(),
                incoming.source(),
                null,
                incoming.trackId(),
                incoming.url(),
                incoming.title(),
                incoming.artist(),
                incoming.durationMs(),
                incoming.artworkUrl(),
                true,
                old == null ? incoming.addedAt() : old.addedAt(),
                old == null ? Map.of() : old.memberships(),
                old == null ? 0 : Math.incrementExact(old.refreshRevision()));
        return put(saved.withMemberships(memberships(saved, folderIds, true, now)));
    }

    public Library put(LibraryItem item) {
        List<LibraryItem> next = new ArrayList<>(
                items.stream().filter(i -> !i.id().equals(item.id())).toList());
        next.add(item);
        return new Library(folders, next);
    }

    public Library remove(UUID id) {
        LibraryItem item = item(id);
        if (item.source() == LibraryItem.Source.UPLOAD) throw ExceptionCreator.create(DELETE_UPLOAD);
        return new Library(
                folders, items.stream().filter(i -> !i.id().equals(id)).toList());
    }
}
