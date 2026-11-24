package com.jeeklee.loft.playback.infrastructure.external.library;

import com.jeeklee.loft.library.application.service.TrackQueries;
import com.jeeklee.loft.library.application.service.TrackView;
import com.jeeklee.loft.playback.application.port.UploadLookup;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** {@link UploadLookup} over library-app (M5 P6, CONTEXT_MAP playback → library). Ids convert by value. */
@Component
public class LibraryTrackLookup implements UploadLookup {

    private final TrackQueries queries;

    public LibraryTrackLookup(TrackQueries queries) {
        this.queries = queries;
    }

    @Override
    public Optional<UploadRef> find(UploadId uploadId) {
        return queries.find(new com.jeeklee.loft.library.domain.model.track.TrackId(uploadId.value()))
                .map(LibraryTrackLookup::ref);
    }

    private static UploadRef ref(TrackView view) {
        return new UploadRef(new MemberId(view.ownerId().value()), view.title(), view.durationMs(), view.hasCover());
    }
}
