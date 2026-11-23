package com.jeeklee.loft.library.application.service;

import static com.jeeklee.loft.library.domain.exception.LibraryErrorCode.*;

import com.jeeklee.loft.library.application.port.LibraryPlayback.Resolved;
import com.jeeklee.loft.library.application.repository.LibraryRepository;
import com.jeeklee.loft.library.domain.model.common.MemberId;
import com.jeeklee.loft.library.domain.model.library.Library;
import com.jeeklee.loft.library.domain.model.library.LibraryFolder;
import com.jeeklee.loft.library.domain.model.library.LibraryItem;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Collection transactions serialize by owner, including reconciliation of pre-M14 uploads. */
@Service
public class LibraryService {
    private final LibraryRepository repository;
    private final TrackQueries tracks;
    private final Clock clock;

    public LibraryService(LibraryRepository repository, TrackQueries tracks, Clock clock) {
        this.repository = repository;
        this.tracks = tracks;
        this.clock = clock;
    }

    private record TrackSummary(UUID id, String title, int durationMs, boolean hasCover, Instant createdAt) {}

    private List<TrackSummary> liveTracks(UUID owner) {
        return tracks.mine(new MemberId(owner.toString())).items().stream()
                .map(t -> new TrackSummary(
                        UUID.fromString(t.uploadId().value()),
                        t.title(),
                        Math.toIntExact(t.durationMs()),
                        t.hasCover(),
                        t.createdAt()))
                .toList();
    }

    private record Loaded(Library before, Library library, List<TrackSummary> uploads) {}

    private Loaded current(UUID owner) {
        repository.lock(owner);
        Library library = repository.load(owner);
        Library original = library;
        List<TrackSummary> live = liveTracks(owner);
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
        return new Loaded(original, library, live);
    }

    @Transactional
    public LibraryView get(UUID owner) {
        Loaded loaded = current(owner);
        Library l = loaded.library();
        repository.save(owner, loaded.before(), l);
        Map<UUID, TrackSummary> live = new HashMap<>();
        loaded.uploads().forEach(u -> live.put(u.id(), u));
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
        TrackSummary u = i.uploadId() == null
                ? null
                : liveTracks(owner).stream()
                        .filter(x -> x.id().equals(i.uploadId()))
                        .findFirst()
                        .orElseThrow(() -> ExceptionCreator.create(NOT_FOUND));
        return view(i, u);
    }

    private LibraryView.Item view(LibraryItem i, @Nullable TrackSummary u) {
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
                i.playable(),
                i.memberships().keySet().stream().sorted().toList(),
                i.memberships(),
                i.addedAt());
    }

    @Transactional
    public LibraryFolder createFolder(UUID owner, String name, @Nullable UUID parent) {
        Loaded loaded = current(owner);
        Library l = loaded.library();
        UUID id = UUID.randomUUID();
        l = l.createFolder(id, name, parent, clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS));
        repository.save(owner, loaded.before(), l);
        return l.folder(id);
    }

    @Transactional
    public LibraryFolder rename(UUID owner, UUID id, String name) {
        Loaded loaded = current(owner);
        Library l = loaded.library().rename(id, name);
        repository.save(owner, loaded.before(), l);
        return l.folder(id);
    }

    @Transactional
    public LibraryFolder move(UUID owner, UUID id, @Nullable UUID parent) {
        Loaded loaded = current(owner);
        Library l = loaded.library().move(id, parent);
        repository.save(owner, loaded.before(), l);
        return l.folder(id);
    }

    @Transactional
    public void deleteFolder(UUID owner, UUID id) {
        Loaded loaded = current(owner);
        Library l = loaded.library().deleteFolder(id);
        repository.save(owner, loaded.before(), l);
    }

    public record Saved(LibraryView.Item item, boolean created) {}

    @Transactional
    public Saved saveSoundCloud(UUID owner, Resolved track, int duration, List<UUID> folders) {
        Loaded loaded = current(owner);
        Library l = loaded.library();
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
        repository.save(owner, loaded.before(), l);
        LibraryItem saved = l.items().stream()
                .filter(i -> track.trackId().equals(i.trackId()))
                .findFirst()
                .orElseThrow();
        return new Saved(view(owner, saved), created);
    }

    @Transactional
    public LibraryView.Item saveUpload(UUID owner, UUID upload, List<UUID> folders) {
        Loaded loaded = current(owner);
        Library l = loaded.library();
        LibraryItem item = l.items().stream()
                .filter(i -> upload.equals(i.uploadId()))
                .findFirst()
                .orElseThrow(() -> ExceptionCreator.create(NOT_FOUND));
        item = item.withMemberships(
                l.memberships(item, folders, true, clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS)));
        repository.save(owner, loaded.before(), l.put(item));
        return view(owner, item);
    }

    @Transactional
    public LibraryView.Item folders(UUID owner, UUID id, List<UUID> folders) {
        Loaded loaded = current(owner);
        Library l = loaded.library();
        LibraryItem item = l.item(id);
        item = item.withMemberships(
                l.memberships(item, folders, false, clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS)));
        repository.save(owner, loaded.before(), l.put(item));
        return view(owner, item);
    }

    @Transactional
    public void removeMembership(UUID owner, UUID id, UUID folder) {
        Loaded loaded = current(owner);
        Library l = loaded.library();
        var unused = l.folder(folder);
        LibraryItem i = l.item(id);
        Map<UUID, java.time.Instant> m = new HashMap<>(i.memberships());
        m.remove(folder);
        repository.save(owner, loaded.before(), l.put(i.withMemberships(m)));
    }

    @Transactional
    public void deleteItem(UUID owner, UUID id) {
        Loaded loaded = current(owner);
        Library l = loaded.library().remove(id);
        repository.save(owner, loaded.before(), l);
    }

    @Transactional
    public LibraryItem forEnqueue(UUID owner, UUID id) {
        Loaded loaded = current(owner);
        Library l = loaded.library();
        LibraryItem i = l.item(id);
        if (!i.playable()) throw ExceptionCreator.create(UNPLAYABLE);
        repository.save(owner, loaded.before(), l);
        return i;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markUnplayable(UUID owner, UUID id, long expectedRefreshRevision) {
        repository.lock(owner);
        Library l = repository.load(owner);
        l.items().stream()
                .filter(i -> i.id().equals(id) && i.refreshRevision() == expectedRefreshRevision)
                .findFirst()
                .ifPresent(i -> repository.save(owner, l, l.put(i.unplayable())));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void uploadDeleted(UUID owner, UUID upload) {
        repository.lock(owner);
        Library l = repository.load(owner);
        repository.save(
                owner,
                l,
                new Library(
                        l.folders(),
                        l.items().stream()
                                .filter(i -> !upload.equals(i.uploadId()))
                                .toList()));
    }
}
