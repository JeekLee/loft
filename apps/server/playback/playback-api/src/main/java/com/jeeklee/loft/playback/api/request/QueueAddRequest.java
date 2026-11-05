package com.jeeklee.loft.playback.api.request;

import com.jeeklee.loft.playback.domain.model.ItemSource;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

/**
 * {@code POST /api/studios/{studioId}/queue} body: {@code {source:"YOUTUBE", url, durationMs?}} or
 * {@code {source:"UPLOAD", uploadId, perform?}}. A field the source needs but the body lacks is {@code COM-400}.
 */
@Schema(name = "QueueAddRequest")
public record QueueAddRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull
        ItemSource source,

        @Schema(
                description =
                        "SOUNDCLOUD: public track link; YOUTUBE: the video link (watch, youtu.be, shorts, music, embed)")
        @Nullable
        String url,

        @Schema(
                description =
                        "SOUNDCLOUD (required, 1 s-20 min) or YOUTUBE without a server API key: the length the adder's player measured, 1 s-20 min;"
                                + " ignored when the server knows it")
        @Nullable
        Integer durationMs,

        @Schema(description = "UPLOAD: one of the caller's own uploads") @Nullable
        String uploadId,

        @Schema(description = "UPLOAD: an M6 perform song (needs LRC lyrics); default false") @Nullable
        Boolean perform) {}
