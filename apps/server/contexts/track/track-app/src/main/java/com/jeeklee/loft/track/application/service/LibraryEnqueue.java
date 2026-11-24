package com.jeeklee.loft.track.application.service;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.track.application.port.TrackPlayback;
import com.jeeklee.loft.track.domain.model.library.LibraryEntry;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** No outer transaction: playback commits independently, and the failure mark must survive the rethrow. */
@Service
public class LibraryEnqueue {
    private final LibraryService library;
    private final TrackPlayback playback;

    public LibraryEnqueue(LibraryService library, TrackPlayback playback) {
        this.library = library;
        this.playback = playback;
    }

    public TrackPlayback.Queued enqueue(UUID owner, boolean admin, String studio, UUID id, boolean perform) {
        LibraryEntry item = library.forEnqueue(owner, id);
        try {
            return playback.enqueue(owner, admin, studio, item, perform);
        } catch (AbstractException e) {
            if (item.source() == LibraryEntry.Source.SOUNDCLOUD
                    && e.errorCode().getCode().equals("PLY-014"))
                library.markUnplayable(owner, id, item.refreshRevision());
            throw e;
        }
    }
}
