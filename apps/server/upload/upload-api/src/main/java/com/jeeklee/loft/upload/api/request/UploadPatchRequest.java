package com.jeeklee.loft.upload.api.request;

import com.jeeklee.loft.upload.domain.model.LyricsKind;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** {@code PATCH /api/uploads/{id}} body: a missing (or null) field stays as it is. */
@Schema(name = "UploadPatchRequest")
public record UploadPatchRequest(
        @Schema(
                types = {"string", "null"},
                description = "New title, 1-100 characters after trimming (UPL-006)")
        @Nullable
        String title,

        @Schema(
                types = {"string", "null"},
                description = "New lyrics, at most 10,000 characters (UPL-005); blank = none")
        @Nullable
        String lyrics,

        @Schema(
                types = {"string", "null"},
                allowableValues = {"NONE", "TEXT", "LRC"},
                description = "NONE clears the lyrics; LRC needs at least one [mm:ss.xx] line (UPL-005); without it, "
                        + "lyrics with a time tag are LRC and others TEXT")
        @Nullable
        LyricsKind lyricsKind) {}
