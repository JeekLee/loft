package com.jeeklee.loft.studio.domain.model.studio;

/**
 * A floor of the building, from 1. Floor 1 (the main hall and the two public studios) is static; studios are
 * allocated on floors {@link #FIRST_ALLOCATABLE} and up, which come from {@code studio_floor} rows.
 */
public record FloorNumber(int value) implements Comparable<FloorNumber> {

    public static final FloorNumber GROUND = new FloorNumber(1);
    public static final int FIRST_ALLOCATABLE = 2;

    public FloorNumber {
        if (value < 1) {
            throw new IllegalArgumentException("Floor number must be at least 1");
        }
    }

    /** True for floors whose slots are allocated to users (2 and up). */
    public boolean allocatable() {
        return value >= FIRST_ALLOCATABLE;
    }

    public FloorNumber next() {
        return new FloorNumber(value + 1);
    }

    @Override
    public int compareTo(FloorNumber other) {
        return Integer.compare(value, other.value);
    }

    @Override
    public String toString() {
        return Integer.toString(value);
    }
}
