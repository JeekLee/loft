package com.jeeklee.loft.library.application.service;

import org.jspecify.annotations.Nullable;

/** Optional title supplied when creating or updating an upload. */
public record TrackMeta(@Nullable String title) {
    public static TrackMeta empty() {
        return new TrackMeta(null);
    }
}
