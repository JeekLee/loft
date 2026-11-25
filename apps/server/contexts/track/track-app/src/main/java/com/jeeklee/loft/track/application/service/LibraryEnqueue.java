package com.jeeklee.loft.track.application.service;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.track.application.port.TrackPlayback;
import com.jeeklee.loft.track.domain.model.library.LibraryEntry;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** No outer transaction: playback commits independently, and the failure mark must survive the rethrow. */
@Service
@RequiredArgsConstructor
public class LibraryEnqueue {
    private final LibraryService libraryService;
    private final TrackPlayback trackPlayback;

    public TrackPlayback.Queued enqueue(UUID owner, boolean admin, String studio, UUID id, boolean perform) {
        LibraryEntry item = libraryService.forEnqueue(owner, id);
        try {
            return trackPlayback.enqueue(owner, admin, studio, item, perform);
        } catch (AbstractException e) {
            if (item.source() == LibraryEntry.Source.SOUNDCLOUD
                    && e.errorCode().getCode().equals("PLY-014"))
                libraryService.markUnplayable(owner, id, item.refreshRevision());
            throw e;
        }
    }
}
