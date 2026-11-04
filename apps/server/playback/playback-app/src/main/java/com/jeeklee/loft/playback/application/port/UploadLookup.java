package com.jeeklee.loft.playback.application.port;

import com.jeeklee.loft.playback.domain.model.LyricsKind;
import com.jeeklee.loft.playback.domain.model.MemberId;
import com.jeeklee.loft.playback.domain.model.UploadId;
import java.util.Optional;

/** Uploaded mp3s, from the upload BC (M5 P6 implements it; until then a fallback finds none). */
public interface UploadLookup {

    Optional<UploadRef> find(UploadId uploadId);

    /** What playback needs to know about an upload. */
    record UploadRef(MemberId ownerId, String title, long durationMs, LyricsKind lyricsKind, boolean hasCover) {}
}
