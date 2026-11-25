package com.jeeklee.loft.track.application.dto;

import com.jeeklee.loft.track.domain.model.library.LibraryFolder;
import java.time.Instant;
import java.util.*;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

public record LibraryView(
        @NonNull List<LibraryFolder> folders,
        @NonNull List<Item> items,
        @NonNull Limits limits) {
    public record Limits(int maxItems, int maxFolders, int maxDepth, int folderNameMax) {}

    public record Item(
            @NonNull UUID id,
            @NonNull String source,
            @Nullable UUID uploadId,
            @Nullable String trackId,
            @Nullable String url,
            @NonNull String title,
            @Nullable String artist,
            int durationMs,
            @Nullable String artworkUrl,
            boolean hasCover,
            boolean playable,
            @NonNull List<UUID> folderIds,
            @NonNull Map<UUID, Instant> folderAddedAt,
            @NonNull Instant addedAt) {}
}
