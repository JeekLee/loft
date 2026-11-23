package com.jeeklee.loft.studio.domain.model.studio;

/** Lifecycle of a studio row. Public studios are always ALLOCATED (open); an allocated studio ends REVOKED (by an admin) or RETURNED (by its owner). */
public enum StudioStatus {
    ALLOCATED,
    REVOKED,
    RETURNED
}
