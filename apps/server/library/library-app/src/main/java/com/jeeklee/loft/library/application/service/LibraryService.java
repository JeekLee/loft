package com.jeeklee.loft.library.application.service;

import static com.jeeklee.loft.library.domain.exception.LibraryErrorCode.*;

import com.jeeklee.loft.library.application.port.LibraryPlayback.Resolved;
import com.jeeklee.loft.library.application.port.LibraryUploads;
import com.jeeklee.loft.library.application.repository.LibraryRepository;
import com.jeeklee.loft.library.domain.model.*;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.Clock;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Collection transactions serialize by owner, including reconciliation of pre-M14 uploads. */
@Service
public class LibraryService {
    private final LibraryRepository repository;
    private final LibraryUploads uploads;
    private final Clock clock;

    public LibraryService(LibraryRepository repository, LibraryUploads uploads, Clock clock) {
        this.repository = repository;
        this.uploads = uploads;
        this.clock = clock;
    }

    private Library current(UUID owner) {
        repository.lock(owner);
        Library library = repository.load(owner);
        Library original = library;
        List<LibraryUploads.Upload> live = uploads.mine(owner);
        Set<UUID> ids = new HashSet<>();
        live.forEach(u -> ids.add(u.id()));
        library = new Library(
                library.folders(),
                library.items().stream()
                        .filter(i -> i.source() != LibraryItem.Source.UPLOAD || ids.contains(i.uploadId()))
                        .toList());
        for (var u : live) {
            boolean exists = library.items().stream().anyMatch(i -> u.id().equals(i.uploadId()));
            if (!exists)
                library = library.put(new LibraryItem(
                        UUID.randomUUID(),
                        LibraryItem.Source.UPLOAD,
                        u.id(),
                        null,
                        null,
                        u.title(),
                        null,
                        u.durationMs(),
                        null,
                        true,
                        u.createdAt(),
                        Map.of()));
        }
        if (!library.equals(original)) repository.save(owner, library);
        return library;
    }

    @Transactional
    public LibraryView get(UUID owner) {
        Library l = current(owner);
        Map<UUID, LibraryUploads.Upload> live = new HashMap<>();
        uploads.mine(owner).forEach(u -> live.put(u.id(), u));
        return new LibraryView(
                l.folders(),
                l.items().stream()
                        .sorted(Comparator.comparing(LibraryItem::addedAt)
                                .reversed()
                                .thenComparing(LibraryItem::id))
                        .map(i -> view(i, i.uploadId() == null ? null : live.get(i.uploadId())))
                        .toList(),
                new LibraryView.Limits(
                        Library.MAX_ITEMS, Library.MAX_FOLDERS, Library.MAX_DEPTH, Library.FOLDER_NAME_MAX));
    }

    private LibraryView.Item view(UUID owner, LibraryItem i) {
        LibraryUploads.Upload u = i.uploadId() == null
                ? null
                : uploads.mine(owner).stream()
                        .filter(x -> x.id().equals(i.uploadId()))
                        .findFirst()
                        .orElseThrow(() -> ExceptionCreator.create(NOT_FOUND));
        return view(i, u);
    }

    private LibraryView.Item view(LibraryItem i, LibraryUploads.@Nullable Upload u) {
        return new LibraryView.Item(
                i.id(),
                i.source().name(),
                i.uploadId(),
                i.trackId(),
                i.url(),
                u == null ? i.title() : u.title(),
                i.artist(),
                u == null ? i.durationMs() : u.durationMs(),
                i.artworkUrl(),
                u != null && u.hasCover(),
                u == null ? "NONE" : u.lyricsKind(),
                i.playable(),
                i.memberships().keySet().stream().sorted().toList(),
                i.memberships(),
                i.addedAt());
    }

    @Transactional
    public LibraryFolder createFolder(UUID owner, String name, @Nullable UUID parent) {
        Library l = current(owner);
        UUID id = UUID.randomUUID();
        l = l.createFolder(id, name, parent, clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS));
        repository.save(owner, l);
        return l.folder(id);
    }

    @Transactional
    public LibraryFolder rename(UUID owner, UUID id, String name) {
        Library l = current(owner).rename(id, name);
        repository.save(owner, l);
        return l.folder(id);
    }

    @Transactional
    public LibraryFolder move(UUID owner, UUID id, @Nullable UUID parent) {
        Library l = current(owner).move(id, parent);
        repository.save(owner, l);
        return l.folder(id);
    }

    @Transactional
    public void deleteFolder(UUID owner, UUID id) {
        Library l = current(owner).deleteFolder(id);
        repository.save(owner, l);
    }

    public record Saved(LibraryView.Item item, boolean created) {}

    @Transactional
    public Saved saveSoundCloud(UUID owner, Resolved track, int duration, List<UUID> folders) {
        Library l = current(owner);
        boolean created = l.items().stream().noneMatch(i -> track.trackId().equals(i.trackId()));
        LibraryItem incoming = new LibraryItem(
                UUID.randomUUID(),
                LibraryItem.Source.SOUNDCLOUD,
                null,
                track.trackId(),
                track.url(),
                track.title(),
                track.artist(),
                duration,
                track.artworkUrl(),
                true,
                clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS),
                Map.of());
        l = l.saveSoundCloud(incoming, folders, clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS));
        repository.save(owner, l);
        LibraryItem saved = l.items().stream()
                .filter(i -> track.trackId().equals(i.trackId()))
                .findFirst()
                .orElseThrow();
        return new Saved(view(owner, saved), created);
    }

    @Transactional
    public LibraryView.Item saveUpload(UUID owner, UUID upload, List<UUID> folders) {
        Library l = current(owner);
        LibraryItem item = l.items().stream()
                .filter(i -> upload.equals(i.uploadId()))
                .findFirst()
                .orElseThrow(() -> ExceptionCreator.create(NOT_FOUND));
        item = item.withMemberships(
                l.memberships(item, folders, true, clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS)));
        repository.save(owner, l.put(item));
        return view(owner, item);
    }

    @Transactional
    public LibraryView.Item folders(UUID owner, UUID id, List<UUID> folders) {
        Library l = current(owner);
        LibraryItem item = l.item(id);
        item = item.withMemberships(
                l.memberships(item, folders, false, clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS)));
        repository.save(owner, l.put(item));
        return view(owner, item);
    }

    @Transactional
    public void removeMembership(UUID owner, UUID id, UUID folder) {
        Library l = current(owner);
        var unused = l.folder(folder);
        LibraryItem i = l.item(id);
        Map<UUID, java.time.Instant> m = new HashMap<>(i.memberships());
        m.remove(folder);
        repository.save(owner, l.put(i.withMemberships(m)));
    }

    @Transactional
    public void deleteItem(UUID owner, UUID id) {
        Library l = current(owner).remove(id);
        repository.save(owner, l);
    }

    @Transactional
    public LibraryItem forEnqueue(UUID owner, UUID id) {
        Library l = current(owner);
        LibraryItem i = l.item(id);
        if (!i.playable()) throw ExceptionCreator.create(UNPLAYABLE);
        return i;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markUnplayable(UUID owner, UUID id) {
        repository.lock(owner);
        Library l = repository.load(owner);
        l.items().stream()
                .filter(i -> i.id().equals(id))
                .findFirst()
                .ifPresent(i -> repository.save(owner, l.put(i.unplayable())));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void uploadDeleted(UUID owner, UUID upload) {
        repository.lock(owner);
        Library l = repository.load(owner);
        repository.save(
                owner,
                new Library(
                        l.folders(),
                        l.items().stream()
                                .filter(i -> !upload.equals(i.uploadId()))
                                .toList()));
    }
}
