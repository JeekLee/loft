package com.jeeklee.loft.playback.api.request;

import com.jeeklee.loft.playback.domain.model.ItemSource;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** Hall adds use the studio's YouTube duration rules, or one of the admin's own uploads. */
@Schema(name = "HallAddRequest")
public record HallAddRequest(
        @Schema(description = "UPLOAD (default) or YOUTUBE") @Nullable
        ItemSource source,

        @Schema(description = "UPLOAD: one of the caller's own uploads") @Nullable
        String uploadId,

        @Schema(description = "YOUTUBE: the video link") @Nullable
        String url,

        @Schema(
                description =
                        "YOUTUBE without a server API key: measured preview length; ignored when the server knows it")
        @Nullable
        Integer durationMs) {}
