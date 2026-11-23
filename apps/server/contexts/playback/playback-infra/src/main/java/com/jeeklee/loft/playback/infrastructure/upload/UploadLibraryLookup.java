package com.jeeklee.loft.playback.infrastructure.upload;

import com.jeeklee.loft.playback.application.port.UploadLookup;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import com.jeeklee.loft.upload.application.service.UploadQueries;
import com.jeeklee.loft.upload.application.service.UploadView;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** {@link UploadLookup} over upload-app (M5 P6, CONTEXT_MAP playback → upload). Ids convert by value. */
@Component
public class UploadLibraryLookup implements UploadLookup {

    private final UploadQueries queries;

    public UploadLibraryLookup(UploadQueries queries) {
        this.queries = queries;
    }

    @Override
    public Optional<UploadRef> find(UploadId uploadId) {
        return queries.find(new com.jeeklee.loft.upload.domain.model.upload.UploadId(uploadId.value()))
                .map(UploadLibraryLookup::ref);
    }

    private static UploadRef ref(UploadView view) {
        return new UploadRef(new MemberId(view.ownerId().value()), view.title(), view.durationMs(), view.hasCover());
    }
}
