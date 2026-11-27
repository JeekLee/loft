package com.jeeklee.loft.identity.application.event;

/** Producer-owned schema v1; authVersion is deferred until the authentication model owns it. */
public record AccountDeleted(String userId, long deletedAt) {
    public static final String NAME = "identity.account-deleted";
}
