package com.jeeklee.loft.world.domain.model.presence;

/** Why a presence left a floor (protocol {@code PresenceLeftReason}). */
public enum LeaveReason {
    /** The connection dropped and the grace period expired. */
    DISCONNECTED,
    /** Took the elevator to another floor. */
    FLOOR_CHANGED,
    /** Removed by the server (signed out, account deleted). */
    REMOVED
}
