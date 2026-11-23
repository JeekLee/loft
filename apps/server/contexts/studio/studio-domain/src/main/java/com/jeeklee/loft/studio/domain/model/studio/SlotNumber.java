package com.jeeklee.loft.studio.domain.model.studio;

/** A studio slot on a floor, 1-4: the {@code slot} property of a door in the {@code floor-template} map. */
public record SlotNumber(int value) implements Comparable<SlotNumber> {

    public static final int MIN = 1;
    public static final int MAX = 4;

    public SlotNumber {
        if (value < MIN || value > MAX) {
            throw new IllegalArgumentException("Slot number must be " + MIN + "-" + MAX);
        }
    }

    @Override
    public int compareTo(SlotNumber other) {
        return Integer.compare(value, other.value);
    }

    @Override
    public String toString() {
        return Integer.toString(value);
    }
}
