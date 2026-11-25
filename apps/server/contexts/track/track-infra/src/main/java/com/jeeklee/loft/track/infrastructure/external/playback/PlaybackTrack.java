package com.jeeklee.loft.track.infrastructure.external.playback;

import com.jeeklee.loft.playback.application.dto.*;
import com.jeeklee.loft.playback.application.service.LibraryPlaybackRequests;
import com.jeeklee.loft.track.application.port.TrackPlayback;
import com.jeeklee.loft.track.domain.model.library.LibraryEntry;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class PlaybackTrack implements TrackPlayback {
    private final LibraryPlaybackRequests libraryPlaybackRequests;

    @Override
    public Resolved resolve(String input) {
        var result = libraryPlaybackRequests.resolve(input);
        return new Resolved(result.url(), result.trackId(), result.title(), result.artist(), result.artworkUrl());
    }

    @Override
    public void checkBatch(UUID owner, boolean admin, String studio, Target target) {
        libraryPlaybackRequests.checkBatch(owner.toString(), admin, studio, target == Target.PLAYLIST);
    }

    @Override
    public @Nullable Queued enqueueUnlessPresent(
            UUID owner, boolean admin, String studio, LibraryEntry item, Target target) {
        var result = libraryPlaybackRequests.enqueueUnlessPresent(
                owner.toString(), admin, studio, input(item), target == Target.PLAYLIST);
        return result == null ? null : queued(result);
    }

    @Override
    public Queued enqueue(UUID owner, boolean sessionAdmin, String studio, LibraryEntry item, boolean perform) {
        return queued(libraryPlaybackRequests.enqueue(owner.toString(), sessionAdmin, studio, input(item), perform));
    }

    private static LibraryPlaybackInput input(LibraryEntry item) {
        return new LibraryPlaybackInput(
                item.source().name(),
                item.url(),
                item.durationMs(),
                item.uploadId() == null ? null : item.uploadId().toString());
    }

    private static Queued queued(PlaybackItemDto view) {
        return new Queued(
                view.id(),
                view.source(),
                view.sourceRef(),
                view.title(),
                view.durationMs(),
                view.thumbnailUrl(),
                new AddedBy(view.addedBy().id(), view.addedBy().name()),
                view.perform(),
                view.hasCover(),
                view.sourceUrl());
    }
}
