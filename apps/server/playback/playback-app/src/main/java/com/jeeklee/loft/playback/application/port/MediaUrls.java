package com.jeeklee.loft.playback.application.port;

import com.jeeklee.loft.playback.domain.model.LyricsKind;
import com.jeeklee.loft.playback.domain.model.UploadId;
import java.time.Instant;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Short-lived read URLs and lyrics of an uploaded mp3, from the upload BC (M5 P6: playback-infra {@code UploadMediaUrls} over
 * upload-app's {@code UploadQueries.media}). Asked only after playback has checked the caller is in the item's audience
 * (ruling R9): the URLs never go into a broadcast.
 */
public interface MediaUrls {

    /** The upload's media now, or empty for an upload that is gone. */
    Optional<ItemMedia> forUpload(UploadId uploadId);

    /**
     * What the media endpoint answers for one uploaded item.
     *
     * @param audioUrl the mp3's read URL (expires at {@code expiresAt})
     * @param coverUrl the cover's read URL, null without a cover
     * @param lyrics the lyrics text (plain or LRC), null without lyrics
     */
    record ItemMedia(
            String audioUrl,
            @Nullable String coverUrl,
            @Nullable String lyrics,
            LyricsKind lyricsKind,
            Instant expiresAt,
            @Nullable Integer encoderDelaySamples,
            @Nullable Integer encoderPaddingSamples) {}
}
