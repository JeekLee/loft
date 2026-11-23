package com.jeeklee.loft.world.domain.model.studio;

/** Why someone came out of a studio. */
public enum StudioExitReason {
    /** Walked out through the exit door. */
    LEFT,
    /** The studio was closed (revoked, returned) and everyone inside was moved out. */
    KICKED,
    CLOSED
}
