package com.jeeklee.loft.playback.infrastructure.external.track;

import com.jeeklee.loft.playback.application.port.UploadLookup;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import com.jeeklee.loft.track.application.dto.UploadDto;
import com.jeeklee.loft.track.application.service.TrackQueries;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** {@link UploadLookup} over track-app (M5 P6, CONTEXT_MAP playback → track). Ids convert by value. */
@Component
@RequiredArgsConstructor
public class TrackLookupAdapter implements UploadLookup {

    private final TrackQueries trackQueries;

    @Override
    public Optional<UploadRef> find(UploadId uploadId) {
        return trackQueries.findUpload(uploadId.value()).map(TrackLookupAdapter::ref);
    }

    private static UploadRef ref(UploadDto view) {
        return new UploadRef(new MemberId(view.ownerId()), view.title(), view.durationMs(), view.hasCover());
    }
}
