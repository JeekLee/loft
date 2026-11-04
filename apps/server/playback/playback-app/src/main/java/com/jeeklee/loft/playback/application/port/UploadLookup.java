package com.jeeklee.loft.playback.application.port;

import com.jeeklee.loft.playback.domain.model.LyricsKind;
import com.jeeklee.loft.playback.domain.model.MemberId;
import com.jeeklee.loft.playback.domain.model.UploadId;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Uploaded mp3s, from the upload BC (M5 P6: playback-infra `UploadLibraryLookup` over upload-app). */
public interface UploadLookup {

    Optional<UploadRef> find(UploadId uploadId);

    /** The uploads among {@code uploadIds} that exist (an implementation may answer with one query). */
    default Map<UploadId, UploadRef> findAll(Collection<UploadId> uploadIds) {
        Map<UploadId, UploadRef> found = new HashMap<>();
        for (UploadId id : uploadIds) {
            find(id).ifPresent(upload -> found.put(id, upload));
        }
        return found;
    }

    /** What playback needs to know about an upload. */
    record UploadRef(MemberId ownerId, String title, long durationMs, LyricsKind lyricsKind, boolean hasCover) {}
}
