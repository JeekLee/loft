package com.jeeklee.loft.playback.domain.model.channel;

import java.util.Objects;

/**
 * The item a channel plays: listeners play it at {@code serverNow − startedAtMs − delayMs} (negative = not yet).
 *
 * @param startedAtMs server epoch millis of position 0 (before the audience delay)
 * @param delayMs the channel's {@link ListenerDelay} when this item started; fixed for the item (ruling R6)
 */
public record NowPlaying(ItemId itemId, long startedAtMs, int durationMs, int delayMs, boolean fromPlaylist) {

    public NowPlaying(ItemId itemId, long startedAtMs, int durationMs, int delayMs) {
        this(itemId, startedAtMs, durationMs, delayMs, false);
    }

    public NowPlaying {
        Objects.requireNonNull(itemId, "itemId");
    }

    /** When the server moves on: the end of the item in server time ({@code startedAt + duration}). */
    public long endsAtMs() {
        return startedAtMs + durationMs;
    }
}
