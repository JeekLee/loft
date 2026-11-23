package com.jeeklee.loft.studio.domain.model.studio;

import java.util.Comparator;
import java.util.Objects;

/** Where a studio sits: a floor and a slot on it (e.g. "3층 2호"). Ordered by floor, then slot. */
public record FloorSlot(FloorNumber floor, SlotNumber slot) implements Comparable<FloorSlot> {

    private static final Comparator<FloorSlot> ORDER =
            Comparator.comparing(FloorSlot::floor).thenComparing(FloorSlot::slot);

    public FloorSlot {
        Objects.requireNonNull(floor, "floor");
        Objects.requireNonNull(slot, "slot");
    }

    public static FloorSlot of(int floor, int slot) {
        return new FloorSlot(new FloorNumber(floor), new SlotNumber(slot));
    }

    @Override
    public int compareTo(FloorSlot other) {
        return ORDER.compare(this, other);
    }
}
