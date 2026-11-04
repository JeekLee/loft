package com.jeeklee.loft.playback.api.request;

import com.jeeklee.loft.playback.domain.model.ItemSource;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

/**
 * {@code POST /api/admin/hall-playlist} body: one of the admin's own uploads. {@code source} may be left out
 * (UPLOAD); any other source is {@code PLY-012} (ruling R11: the hall plays uploaded mp3s only).
 */
@Schema(name = "HallAddRequest")
public record HallAddRequest(
        @Schema(description = "UPLOAD (default); anything else is refused with PLY-012") @Nullable
        ItemSource source,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "One of the caller's own uploads")
        @NotNull
        @Nullable
        String uploadId) {}
