package com.jeeklee.loft.track.application.service;

import static com.jeeklee.loft.track.domain.exception.LibraryErrorCode.*;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.track.application.dto.LibraryView;
import com.jeeklee.loft.track.application.port.TrackPlayback.Resolved;
import com.jeeklee.loft.track.application.repository.LibraryRepository;
import com.jeeklee.loft.track.domain.model.common.MemberId;
import com.jeeklee.loft.track.domain.model.library.*;
import com.jeeklee.loft.track.domain.model.track.*;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Collection transactions serialize by owner, while uploads create their bag entry atomically. */
@Service
@RequiredArgsConstructor
public class LibraryService {
    private final LibraryRepository libraryRepository;
    private final TrackQueries trackQueries;
    private final Clock clock;
    private final com.jeeklee.loft.track.application.port.TrackPlayback trackPlayback;

    public Resolved resolve(String input, int durationMs) {
        Library.duration(durationMs);
        return trackPlayback.resolve(input);
    }

    private record TrackSummary(UUID id, String title, int durationMs, boolean hasCover, Instant createdAt) {}

    private List<TrackSummary> liveTracks(UUID owner) {
        return trackQueries.mine(new MemberId(owner.toString())).items().stream()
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
        libraryRepository.lock(owner);
        Library library = libraryRepository.load(owner);
        return new Loaded(library, library, liveTracks(owner));
    }

    @Transactional
    public LibraryView get(UUID owner) {
        Loaded loaded = current(owner);
        Library l = loaded.library();
        libraryRepository.save(owner, loaded.before(), l);
        Map<UUID, TrackSummary> live = new HashMap<>();
        loaded.uploads().forEach(u -> live.put(u.id(), u));
        return new LibraryView(
                l.folders().stream().map(LibraryView.Folder::of).toList(),
                l.items().stream()
                        .sorted(Comparator.comparing(LibraryEntry::addedAt)
                                .reversed()
                                .thenComparing(LibraryEntry::id))
                        .map(i -> view(i, i.uploadId() == null ? null : live.get(i.uploadId())))
                        .toList(),
                new LibraryView.Limits(
                        Library.MAX_ITEMS, Library.MAX_FOLDERS, Library.MAX_DEPTH, Library.FOLDER_NAME_MAX));
    }

    private LibraryView.Item view(UUID owner, LibraryEntry i) {
        TrackSummary u = i.uploadId() == null
                ? null
                : liveTracks(owner).stream()
                        .filter(x -> x.id().equals(i.uploadId()))
                        .findFirst()
                        .orElseThrow(() -> ExceptionCreator.create(NOT_FOUND));
        return view(i, u);
    }

    private LibraryView.Item view(LibraryEntry i, @Nullable TrackSummary u) {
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
    public LibraryView.Folder createFolder(UUID owner, String name, @Nullable UUID parent) {
        Loaded loaded = current(owner);
        Library l = loaded.library();
        UUID id = UUID.randomUUID();
        l = l.createFolder(id, name, parent, clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS));
        libraryRepository.save(owner, loaded.before(), l);
        return LibraryView.Folder.of(l.folder(id));
    }

    @Transactional
    public LibraryView.Folder rename(UUID owner, UUID id, String name) {
        Loaded loaded = current(owner);
        Library l = loaded.library().rename(id, name);
        libraryRepository.save(owner, loaded.before(), l);
        return LibraryView.Folder.of(l.folder(id));
    }

    @Transactional
    public LibraryView.Folder move(UUID owner, UUID id, @Nullable UUID parent) {
        Loaded loaded = current(owner);
        Library l = loaded.library().move(id, parent);
        libraryRepository.save(owner, loaded.before(), l);
        return LibraryView.Folder.of(l.folder(id));
    }

    @Transactional
    public void deleteFolder(UUID owner, UUID id) {
        Loaded loaded = current(owner);
        Library l = loaded.library().deleteFolder(id);
        libraryRepository.save(owner, loaded.before(), l);
    }

    public record Saved(LibraryView.Item item, boolean created) {}

    @Transactional
    public Saved saveSoundCloud(UUID owner, Resolved track, int duration, List<UUID> folders) {
        Loaded loaded = current(owner);
        Library l = loaded.library();
        boolean created = l.items().stream().noneMatch(i -> track.trackId().equals(i.trackId()));
        Instant now = clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        TrackId trackId = TrackId.of(UUID.randomUUID());
        LibraryEntry incoming = new LibraryEntry(
                new LibraryTrack(LibraryTrackId.of(UUID.randomUUID()), MemberId.of(owner), trackId, now, Map.of()),
                new SoundCloudTrack(
                        trackId,
                        MemberId.of(owner),
                        track.trackId(),
                        track.url(),
                        track.title(),
                        track.artist(),
                        duration,
                        track.artworkUrl(),
                        true,
                        0,
                        now));
        l = l.saveSoundCloud(incoming, folders, clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS));
        libraryRepository.save(owner, loaded.before(), l);
        LibraryEntry saved = l.items().stream()
                .filter(i -> track.trackId().equals(i.trackId()))
                .findFirst()
                .orElseThrow();
        return new Saved(view(owner, saved), created);
    }

    @Transactional
    public LibraryView.Item saveUpload(UUID owner, UUID upload, List<UUID> folders) {
        Loaded loaded = current(owner);
        Library l = loaded.library();
        LibraryEntry item = l.items().stream()
                .filter(i -> upload.equals(i.uploadId()))
                .findFirst()
                .orElseThrow(() -> ExceptionCreator.create(NOT_FOUND));
        item = item.withMemberships(
                l.memberships(item, folders, true, clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS)));
        libraryRepository.save(owner, loaded.before(), l.put(item));
        return view(owner, item);
    }

    @Transactional
    public LibraryView.Item folders(UUID owner, UUID id, List<UUID> folders) {
        Loaded loaded = current(owner);
        Library l = loaded.library();
        LibraryEntry item = l.item(id);
        item = item.withMemberships(
                l.memberships(item, folders, false, clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS)));
        libraryRepository.save(owner, loaded.before(), l.put(item));
        return view(owner, item);
    }

    @Transactional
    public void removeMembership(UUID owner, UUID id, UUID folder) {
        Loaded loaded = current(owner);
        Library l = loaded.library();
        var unused = l.folder(folder);
        LibraryEntry i = l.item(id);
        Map<UUID, java.time.Instant> m = new HashMap<>(i.memberships());
        m.remove(folder);
        libraryRepository.save(owner, loaded.before(), l.put(i.withMemberships(m)));
    }

    @Transactional
    public void deleteItem(UUID owner, UUID id) {
        Loaded loaded = current(owner);
        Library l = loaded.library().remove(id);
        libraryRepository.save(owner, loaded.before(), l);
    }

    @Transactional
    public LibraryEntry forEnqueue(UUID owner, UUID id) {
        Loaded loaded = current(owner);
        Library l = loaded.library();
        LibraryEntry i = l.item(id);
        if (!i.playable()) throw ExceptionCreator.create(UNPLAYABLE);
        libraryRepository.save(owner, loaded.before(), l);
        return i;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markUnplayable(UUID owner, UUID id, long expectedRefreshRevision) {
        libraryRepository.lock(owner);
        Library l = libraryRepository.load(owner);
        l.items().stream()
                .filter(i -> i.id().equals(id) && i.refreshRevision() == expectedRefreshRevision)
                .findFirst()
                .ifPresent(i -> libraryRepository.save(owner, l, l.put(i.unplayable())));
    }
}
