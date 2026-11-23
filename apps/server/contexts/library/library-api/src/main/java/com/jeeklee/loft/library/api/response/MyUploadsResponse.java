package com.jeeklee.loft.library.api.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** {@code GET /api/me/uploads}. */
@Schema(name = "MyUploads")
public record MyUploadsResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Newest first")
        List<UploadResponse> items,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Bytes used by every mp3 and cover")
        long usedBytes,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The quota (200 MB)")
        long limitBytes) {}
