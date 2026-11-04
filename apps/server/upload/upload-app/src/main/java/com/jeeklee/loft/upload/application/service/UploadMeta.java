package com.jeeklee.loft.upload.application.service;

import com.jeeklee.loft.upload.domain.model.LyricsKind;
import org.jspecify.annotations.Nullable;

/**
 * What a user sends with a new mp3 or an edit. Every field is optional: on upload a missing title comes from the ID3
 * tag or the file name and missing lyrics mean none; on edit a missing field stays as it is.
 */
public record UploadMeta(
        @Nullable String title,
        @Nullable String lyrics,
        @Nullable LyricsKind lyricsKind) {

    public static UploadMeta empty() {
        return new UploadMeta(null, null, null);
    }
}
