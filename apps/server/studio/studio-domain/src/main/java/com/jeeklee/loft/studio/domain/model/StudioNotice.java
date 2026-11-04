package com.jeeklee.loft.studio.domain.model;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.time.Instant;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A result shown to a user once (ruling R9): an approval (with the new studio's floor and slot), a rejection or a
 * revoke (with the reason). Kept until the user acknowledges it, so a user who was offline sees it on the next
 * visit.
 *
 * @param reason set for a rejection or a revoke
 * @param location the studio's floor and slot; set for an approval and a revoke
 * @param ackedAt when the user acknowledged it; null while it is still shown
 */
@CheckReturnValue
public record StudioNotice(
        NoticeId id,
        MemberId recipient,
        NoticeKind kind,
        StudioName studioName,
        @Nullable Reason reason,
        @Nullable FloorSlot location,
        Instant createdAt,
        @Nullable Instant ackedAt) {

    public StudioNotice {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(recipient, "recipient");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(studioName, "studioName");
        Objects.requireNonNull(createdAt, "createdAt");
    }

    public static StudioNotice create(
            NoticeId id,
            MemberId recipient,
            NoticeKind kind,
            StudioName studioName,
            @Nullable Reason reason,
            @Nullable FloorSlot location,
            Instant now) {
        return new StudioNotice(id, recipient, kind, studioName, reason, location, now, null);
    }

    public boolean acked() {
        return ackedAt != null;
    }

    /** Marks it seen; acknowledging again keeps the first time. */
    public StudioNotice ack(Instant now) {
        if (acked()) {
            return this;
        }
        return new StudioNotice(id, recipient, kind, studioName, reason, location, createdAt, now);
    }
}
