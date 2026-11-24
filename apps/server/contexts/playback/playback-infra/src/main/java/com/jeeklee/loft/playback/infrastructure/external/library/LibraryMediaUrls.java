package com.jeeklee.loft.playback.infrastructure.external.library;

import com.jeeklee.loft.library.application.service.TrackQueries;
import com.jeeklee.loft.playback.application.port.MediaUrls;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import java.net.URI;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * {@link MediaUrls} over library-app's {@code TrackQueries.media} (M5 P6): short-lived read URLs (1 h). Called only after playback checked the audience (Ruling R9). A store that cannot sign a URL throws
 * {@code UPL-008} (503), which the media endpoint passes on.
 */
@Component
public class LibraryMediaUrls implements MediaUrls {

    private final TrackQueries queries;

    public LibraryMediaUrls(TrackQueries queries) {
        this.queries = queries;
    }

    @Override
    public Optional<ItemMedia> forUpload(UploadId uploadId) {
        return queries.media(new com.jeeklee.loft.library.domain.model.track.TrackId(uploadId.value()))
                .map(media -> new ItemMedia(
                        media.audioUrl().toString(),
                        media.coverUrl().map(URI::toString).orElse(null),
                        media.expiresAt(),
                        media.encoderDelaySamples(),
                        media.encoderPaddingSamples()));
    }
}
