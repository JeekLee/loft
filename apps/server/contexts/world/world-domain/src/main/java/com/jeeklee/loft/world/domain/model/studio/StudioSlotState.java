package com.jeeklee.loft.world.domain.model.studio;

/** State of a studio door on a floor (Ruling R3). */
public enum StudioSlotState {
    /** Not allocated: the door cannot be entered. */
    EMPTY,
    /** Allocated and open. */
    OCCUPIED,
    /** Allocated and locked with a password. */
    LOCKED
}
