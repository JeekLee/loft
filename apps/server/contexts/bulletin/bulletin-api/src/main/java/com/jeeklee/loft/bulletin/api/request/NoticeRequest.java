package com.jeeklee.loft.bulletin.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(name = "NoticeRequest")
public record NoticeRequest(
        @NotNull
        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Title, 1–60 code points after trimming",
                example = "새 소식")
        String title,

        @NotNull
        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Body, 1–2000 code points after trimming; CRLF and CR become LF",
                example = "반가워요\n함께 곡 들어요")
        String body,

        @NotNull @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Pinned notices come first")
        Boolean pinned) {}
