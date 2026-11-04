package com.jeeklee.loft.upload.api.response;

import com.jeeklee.loft.upload.domain.model.LyricsKind;
import io.swagger.v3.oas.annotations.media.Schema;

/** {@code GET /api/uploads/{id}/lyrics}. */
@Schema(name = "UploadLyrics")
public record UploadLyricsResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Empty when lyricsKind is NONE")
        String lyrics,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                allowableValues = {"NONE", "TEXT", "LRC"})
        LyricsKind lyricsKind) {}
