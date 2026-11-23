package com.jeeklee.loft.playback.api.request;

import com.jeeklee.loft.playback.domain.model.channel.ItemSource;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** Hall adds use the studio's SoundCloud duration rules, or one of the admin's own uploads. */
@Schema(name = "HallAddRequest")
public record HallAddRequest(
        @Schema(description = "UPLOAD (default) or SOUNDCLOUD") @Nullable
        ItemSource source,

        @Schema(description = "UPLOAD: one of the caller's own uploads") @Nullable
        String uploadId,

        @Schema(description = "SOUNDCLOUD: public track link") @Nullable
        String url,

        @Schema(description = "SOUNDCLOUD: required length measured by the adder widget, 1 s-20 min") @Nullable
        Integer durationMs) {}
