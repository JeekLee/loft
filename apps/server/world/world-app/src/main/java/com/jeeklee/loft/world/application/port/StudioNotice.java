package com.jeeklee.loft.world.application.port;

import org.jspecify.annotations.Nullable;

/**
 * The result of a studio application or a revocation, for its user (M4 S5): the stored notice {@code noticeId} (the
 * same id the web acknowledges over HTTP). {@code floorNumber} and {@code slot} are 0 when the notice has no location
 * (a rejection); {@code reason} is null when it has none (an approval).
 */
public record StudioNotice(
        String noticeId,
        Kind kind,
        String studioName,
        @Nullable String reason,
        int floorNumber,
        int slot) {

    public enum Kind {
        APPROVED,
        REJECTED,
        REVOKED
    }
}
