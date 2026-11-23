package com.jeeklee.loft.playback.application.event;

import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import java.time.Instant;
import java.util.Objects;

/**
 * A perform stage began in studio {@code studioId}: {@code performerId} sings {@code itemId} (M22 R16). Published after
 * the channel lock, from playback's single perform-event thread, never inside a transaction; start always precedes
 * the end of the same item. Fires only while perform stages are enabled ({@code loft.features.perform}).
 */
public record PerformStarted(String studioId, ItemId itemId, MemberId performerId, Instant at) {
    public PerformStarted {
        Objects.requireNonNull(studioId);
        Objects.requireNonNull(itemId);
        Objects.requireNonNull(performerId);
        Objects.requireNonNull(at);
    }
}
