package com.jeeklee.loft.playback.domain.model.channel;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.util.Objects;
import java.util.Optional;

/**
 * The result of a {@link Timeline} event.
 *
 * @param timeline the timeline after the event (the same one when nothing changed)
 * @param finished the item that stopped playing (ended, skipped, removed or cut off by an emptied channel); a
 *     queue deletes it, a playlist keeps it
 * @param changed whether the timeline changed (a new item, a stop, or a different occupancy)
 */
@CheckReturnValue
public record Transition(Timeline timeline, Optional<ItemId> finished, boolean changed) {

    public Transition {
        Objects.requireNonNull(timeline, "timeline");
        Objects.requireNonNull(finished, "finished");
    }
}
