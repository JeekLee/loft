package com.jeeklee.loft.playback.application.event;

import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import java.time.Instant;
import lombok.NonNull;

/**
 * A perform stage began in studio {@code studioId}: {@code performerId} sings {@code itemId} (M22 R16). Published after
 * the channel lock, from playback's single perform-event thread, never inside a transaction; start always precedes
 * the end of the same item.
 */
public record PerformStarted(
        @NonNull String studioId,
        @NonNull ItemId itemId,
        @NonNull MemberId performerId,
        @NonNull Instant at) {
    public String itemIdValue() {
        return itemId.value();
    }

    public String performerIdValue() {
        return performerId.value();
    }
}
