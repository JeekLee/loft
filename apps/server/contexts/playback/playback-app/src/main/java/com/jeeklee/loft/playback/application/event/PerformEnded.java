package com.jeeklee.loft.playback.application.event;

import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import java.time.Instant;
import lombok.NonNull;

/** The perform stage of {@code itemId} in studio {@code studioId} ended (M22 R16); see {@link PerformStarted}. */
public record PerformEnded(
        @NonNull String studioId,
        @NonNull ItemId itemId,
        @NonNull Instant at) {
    public String itemIdValue() {
        return itemId.value();
    }

    public static PerformEnded fromValues(String studioId, String itemId, Instant at) {
        return new PerformEnded(studioId, new ItemId(itemId), at);
    }
}
