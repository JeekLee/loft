package com.jeeklee.loft.studio.application.repository;

import com.jeeklee.loft.studio.domain.model.studio.FloorNumber;
import java.time.Instant;
import java.util.List;

/**
 * Port for the allocation floors (2 and up, {@code studio_floor}). Floors are only ever added, never removed;
 * floor 2 always exists (seeded by the migration).
 */
public interface StudioFloorRepository {

    /**
     * Takes the allocation lock for the rest of the surrounding transaction, then returns every floor. Concurrent
     * approvals queue here, so each sees the slots and floors the previous one committed. Requires a transaction.
     */
    List<FloorNumber> lockForAllocation();

    /** Every allocation floor, lowest first. */
    List<FloorNumber> findAll();

    /** Adds {@code floor}; call only under {@link #lockForAllocation()}. */
    void add(FloorNumber floor, Instant now);
}
