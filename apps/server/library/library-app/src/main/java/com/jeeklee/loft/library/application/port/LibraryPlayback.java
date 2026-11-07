package com.jeeklee.loft.library.application.port;

import com.jeeklee.loft.library.domain.model.LibraryItem;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public interface LibraryPlayback {
    Resolved resolve(String input);

    Queued enqueue(UUID owner, boolean sessionAdmin, String studio, LibraryItem item, boolean perform);

    record Resolved(
            String url,
            String trackId,
            String title,
            String artist,
            @Nullable String artworkUrl) {}

    record AddedBy(String id, String name) {}
    /** Same JSON contract as playback's queue-add response, expressed in the caller's language. */
    record Queued(
            String id,
            String source,
            String sourceRef,
            String title,
            int durationMs,
            @Nullable String thumbnailUrl,
            AddedBy addedBy,
            boolean perform,
            String lyricsKind,
            boolean hasCover,
            @Nullable String sourceUrl) {}
}
