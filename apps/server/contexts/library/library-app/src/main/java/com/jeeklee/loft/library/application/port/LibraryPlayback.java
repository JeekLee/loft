package com.jeeklee.loft.library.application.port;

import com.jeeklee.loft.library.domain.model.library.LibraryEntry;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public interface LibraryPlayback {
    enum Target {
        QUEUE,
        PLAYLIST
    }

    void checkBatch(UUID owner, boolean admin, String studio, Target target);

    /** Null means the source was already present, decided atomically by playback. */
    @Nullable
    Queued enqueueUnlessPresent(UUID owner, boolean admin, String studio, LibraryEntry item, Target target);

    Resolved resolve(String input);

    Queued enqueue(UUID owner, boolean sessionAdmin, String studio, LibraryEntry item, boolean perform);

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
            boolean hasCover,
            @Nullable String sourceUrl) {}
}
