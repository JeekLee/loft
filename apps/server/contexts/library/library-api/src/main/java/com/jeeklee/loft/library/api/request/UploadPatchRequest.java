package com.jeeklee.loft.library.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** {@code PATCH /api/uploads/{id}} body: a missing (or null) title stays as it is. */
@Schema(name = "UploadPatchRequest")
public record UploadPatchRequest(
        @Schema(
                types = {"string", "null"},
                description = "New title, 1-100 characters after trimming (UPL-006)")
        @Nullable
        String title) {}
