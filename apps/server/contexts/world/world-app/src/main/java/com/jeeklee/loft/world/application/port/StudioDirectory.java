package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.studio.StudioEntry;
import java.util.List;
import java.util.Optional;

/**
 * The studio directory as the world sees it (M4 S5): every active studio and every floor above the hall, read from
 * the studio BC. Implemented in {@code world-infra} against studio's application layer. Blocking (a database read):
 * never call it on the actor thread; the result enters the actor as {@code LoadDirectory} or {@code StudioChanged}.
 */
public interface StudioDirectory {

    /** Every active studio (public and allocated) and the floors 2 and up, lowest first. */
    Loaded load();

    /** The active studio {@code studioId}, or empty when it is unknown or ended (revoked, returned). */
    Optional<StudioEntry> find(String studioId);

    record Loaded(List<StudioEntry> studios, List<FloorId> floors) {
        public Loaded {
            studios = List.copyOf(studios);
            floors = List.copyOf(floors);
        }
    }
}
