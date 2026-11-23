package com.jeeklee.loft.moderation.domain.model.report;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.time.Instant;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * What the server saw when a report was filed (ruling R12), so it can be handled by hand without storing chat (bubbles
 * are never stored). Built server-side, never taken from the client.
 *
 * @param targetNickname the target's nickname then ({@code name#tag}); null if they had none yet
 * @param capturedAt when the report was filed
 * @param floorId the floor both were on, when the world knows it (M3 V5); null otherwise
 * @param reporterPosition the reporter's position on that floor, or null
 * @param targetPosition the target's position on that floor, or null
 */
@CheckReturnValue
public record ReportContext(
        @Nullable String targetNickname,
        Instant capturedAt,
        @Nullable String floorId,
        @Nullable ContextPosition reporterPosition,
        @Nullable ContextPosition targetPosition) {

    public ReportContext {
        Objects.requireNonNull(capturedAt, "capturedAt");
    }

    /** The minimal context: the target's nickname snapshot and the time, no location. */
    public static ReportContext snapshot(@Nullable String targetNickname, Instant capturedAt) {
        return new ReportContext(targetNickname, capturedAt, null, null, null);
    }

    /** This context with where both people were (filled from the world actor, M3 V5). */
    public ReportContext withLocation(
            String floorId, @Nullable ContextPosition reporterPosition, @Nullable ContextPosition targetPosition) {
        return new ReportContext(targetNickname, capturedAt, floorId, reporterPosition, targetPosition);
    }
}
