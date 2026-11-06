package com.jeeklee.loft.playback.api.response;

import com.jeeklee.loft.playback.application.service.SoundCloudResolveService.ResolvedTrack;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

@Schema(name = "SoundCloudResolveResponse")
public record SoundCloudResolveResponse(
        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Canonical public SoundCloud track permalink")
        String url,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
        String artworkUrl) {
    public static SoundCloudResolveResponse of(ResolvedTrack track) {
        return new SoundCloudResolveResponse(track.url(), track.title(), track.artworkUrl());
    }
}
