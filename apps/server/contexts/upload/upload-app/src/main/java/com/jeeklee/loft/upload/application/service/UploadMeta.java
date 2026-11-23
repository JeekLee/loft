package com.jeeklee.loft.upload.application.service;

import org.jspecify.annotations.Nullable;

/** Optional title supplied when creating or updating an upload. */
public record UploadMeta(@Nullable String title) {
    public static UploadMeta empty() {
        return new UploadMeta(null);
    }
}
