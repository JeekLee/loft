package com.jeeklee.loft.studio.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** {@code POST /api/studio-applications} body. The rules are checked by the use case (STU-009/STU-010). */
@Schema(name = "StudioApplicationRequest")
public record StudioApplicationRequest(
        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Studio name, 1-20 characters on one line after trimming (NFC)",
                example = "루나의 작업실")
        @NotNull
        String name,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Introduction, 0-200 characters (line breaks allowed)",
                example = "같이 곡 들어요")
        @NotNull
        String intro) {}
