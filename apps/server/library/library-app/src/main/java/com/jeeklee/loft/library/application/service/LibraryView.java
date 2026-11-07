package com.jeeklee.loft.library.application.service;

import com.jeeklee.loft.library.domain.model.LibraryFolder;
import java.time.Instant;
import java.util.*;
import org.jspecify.annotations.Nullable;

public record LibraryView(List<LibraryFolder> folders, List<Item> items, Limits limits) {
    public record Limits(int maxItems, int maxFolders, int maxDepth, int folderNameMax) {}

    public record Item(
            UUID id,
            String source,
            @Nullable UUID uploadId,
            @Nullable String trackId,
            @Nullable String url,
            String title,
            @Nullable String artist,
            int durationMs,
            @Nullable String artworkUrl,
            boolean hasCover,
            String lyricsKind,
            boolean playable,
            List<UUID> folderIds,
            Map<UUID, Instant> folderAddedAt,
            Instant addedAt) {}
}
