package com.jeeklee.loft.playback.api.request;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

/**
 * {@code POST /api/studios/{studioId}/queue} body: {@code {source:"SOUNDCLOUD", url, durationMs}} or
 * {@code {source:"UPLOAD", uploadId, perform?}}. A field the source needs but the body lacks is {@code COM-400}.
 */
@Schema(name = "QueueAddRequest")
public record QueueAddRequest(
        @Schema(
                allowableValues = {"UPLOAD", "SOUNDCLOUD"},
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull
        @JsonDeserialize(using = EnumInputDeserializer.class)
        String source,

        @Schema(description = "SOUNDCLOUD: public track link") @Nullable
        String url,

        @Schema(
                description = "SOUNDCLOUD: required length measured by the adder widget, 1 s-20 min;"
                        + " ignored for uploads")
        @Nullable
        Integer durationMs,

        @Schema(description = "UPLOAD: one of the caller's own uploads") @Nullable
        String uploadId,

        @Schema(description = "UPLOAD: an M6 perform song; default false") @Nullable
        Boolean perform) {}
