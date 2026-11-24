package com.jeeklee.loft.playback.infrastructure.external.track;

import com.jeeklee.loft.playback.application.port.UploadLookup;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import com.jeeklee.loft.track.application.service.TrackQueries;
import com.jeeklee.loft.track.application.service.TrackView;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** {@link UploadLookup} over track-app (M5 P6, CONTEXT_MAP playback → track). Ids convert by value. */
@Component
public class TrackLookupAdapter implements UploadLookup {

    private final TrackQueries queries;

    public TrackLookupAdapter(TrackQueries queries) {
        this.queries = queries;
    }

    @Override
    public Optional<UploadRef> find(UploadId uploadId) {
        return queries.find(new com.jeeklee.loft.track.domain.model.track.TrackId(uploadId.value()))
                .map(TrackLookupAdapter::ref);
    }

    private static UploadRef ref(TrackView view) {
        return new UploadRef(new MemberId(view.ownerId().value()), view.title(), view.durationMs(), view.hasCover());
    }
}
