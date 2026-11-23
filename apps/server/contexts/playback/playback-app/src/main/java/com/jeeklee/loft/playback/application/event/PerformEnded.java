package com.jeeklee.loft.playback.application.event;

import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import java.time.Instant;
import java.util.Objects;

/** The perform stage of {@code itemId} in studio {@code studioId} ended (M22 R16); see {@link PerformStarted}. */
public record PerformEnded(String studioId, ItemId itemId, Instant at) {
    public PerformEnded {
        Objects.requireNonNull(studioId);
        Objects.requireNonNull(itemId);
        Objects.requireNonNull(at);
    }
}
