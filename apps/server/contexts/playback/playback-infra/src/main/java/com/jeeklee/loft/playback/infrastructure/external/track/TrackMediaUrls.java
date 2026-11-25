package com.jeeklee.loft.playback.infrastructure.external.track;

import com.jeeklee.loft.playback.application.port.MediaUrls;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import com.jeeklee.loft.track.application.service.TrackQueries;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * {@link MediaUrls} over track-app's {@code TrackQueries.media} (M5 P6): short-lived read URLs (1 h). Called only after playback checked the audience (Ruling R9). A store that cannot sign a URL throws
 * {@code UPL-008} (503), which the media endpoint passes on.
 */
@Component
@RequiredArgsConstructor
public class TrackMediaUrls implements MediaUrls {

    private final TrackQueries trackQueries;

    @Override
    public Optional<ItemMedia> forUpload(UploadId uploadId) {
        return trackQueries
                .media(new com.jeeklee.loft.track.domain.model.track.TrackId(uploadId.value()))
                .map(media -> new ItemMedia(
                        media.audioUrl().toString(),
                        media.coverUrl() == null ? null : media.coverUrl().toString(),
                        media.expiresAt(),
                        media.encoderDelaySamples(),
                        media.encoderPaddingSamples()));
    }
}
