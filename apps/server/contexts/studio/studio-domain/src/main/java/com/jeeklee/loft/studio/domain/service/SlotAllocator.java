package com.jeeklee.loft.studio.domain.service;

import com.jeeklee.loft.studio.domain.model.studio.FloorNumber;
import com.jeeklee.loft.studio.domain.model.studio.FloorSlot;
import com.jeeklee.loft.studio.domain.model.studio.SlotNumber;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Where the next approved studio goes: the lowest free slot on the lowest allocation floor; when every slot of
 * every floor is taken, the caller adds {@link #nextFloor} and allocates its slot 1. Pure functions; the
 * allocation use case serializes callers.
 */
public final class SlotAllocator {

    private SlotAllocator() {}

    /**
     * The lowest free slot.
     *
     * @param floors the allocation floors (2 and up), any order
     * @param taken slots held by active studios (others, e.g. the ground floor's, are ignored)
     * @return empty when every slot of every floor is taken
     * @throws IllegalArgumentException if {@code floors} contains the ground floor
     */
    public static Optional<FloorSlot> lowestFree(Collection<FloorNumber> floors, Set<FloorSlot> taken) {
        List<FloorNumber> sorted = floors.stream().sorted().toList();
        for (FloorNumber floor : sorted) {
            if (!floor.allocatable()) {
                throw new IllegalArgumentException("Floor " + floor + " is not an allocation floor");
            }
            for (int slot = SlotNumber.MIN; slot <= SlotNumber.MAX; slot++) {
                FloorSlot candidate = new FloorSlot(floor, new SlotNumber(slot));
                if (!taken.contains(candidate)) {
                    return Optional.of(candidate);
                }
            }
        }
        return Optional.empty();
    }

    /** The floor to add when all are full: one above the highest, or the first allocation floor if none. */
    public static FloorNumber nextFloor(Collection<FloorNumber> floors) {
        return floors.stream()
                .max(Comparator.naturalOrder())
                .map(FloorNumber::next)
                .orElse(new FloorNumber(FloorNumber.FIRST_ALLOCATABLE));
    }
}
