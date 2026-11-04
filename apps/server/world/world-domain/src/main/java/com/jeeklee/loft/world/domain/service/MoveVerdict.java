package com.jeeklee.loft.world.domain.service;

/** Outcome of checking one move. */
public enum MoveVerdict {
    ACCEPTED,
    /** Target outside the map. */
    OUT_OF_BOUNDS,
    /** Target cell, or a cell on the straight path to it, is a collision cell. */
    BLOCKED,
    /** Farther than speed x elapsed time allows (includes teleports). */
    TOO_FAST
}
