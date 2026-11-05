package com.jeeklee.loft.playback.infrastructure.upload;

import com.jeeklee.loft.playback.application.port.MediaUrls;
import com.jeeklee.loft.playback.domain.model.LyricsKind;
import com.jeeklee.loft.playback.domain.model.UploadId;
import com.jeeklee.loft.upload.application.service.UploadQueries;
import java.net.URI;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * {@link MediaUrls} over upload-app's {@code UploadQueries.media} (M5 P6): short-lived read URLs (1 h) and the
 * lyrics. Called only after playback checked the audience (Ruling R9). A store that cannot sign a URL throws
 * {@code UPL-008} (503), which the media endpoint passes on.
 */
@Component
public class UploadMediaUrls implements MediaUrls {

    private final UploadQueries queries;

    public UploadMediaUrls(UploadQueries queries) {
        this.queries = queries;
    }

    @Override
    public Optional<ItemMedia> forUpload(UploadId uploadId) {
        return queries.media(new com.jeeklee.loft.upload.domain.model.UploadId(uploadId.value()))
                .map(media -> {
                    LyricsKind kind = UploadLibraryLookup.lyricsKind(media.lyricsKind());
                    return new ItemMedia(
                            media.audioUrl().toString(),
                            media.coverUrl().map(URI::toString).orElse(null),
                            kind == LyricsKind.NONE || media.lyrics().isEmpty() ? null : media.lyrics(),
                            kind,
                            media.expiresAt(),
                            media.encoderDelaySamples(),
                            media.encoderPaddingSamples());
                });
    }
}
