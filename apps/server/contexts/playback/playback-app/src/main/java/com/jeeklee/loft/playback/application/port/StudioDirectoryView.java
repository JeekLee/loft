package com.jeeklee.loft.playback.application.port;

import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.playback.domain.model.common.StudioKindView;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** The studios playback may play in, from the studio BC (active ones only: revoked and returned are gone). */
public interface StudioDirectoryView {

    record PublicStudio(String studioId, String name) {}

    default List<PublicStudio> publicStudios() {
        return List.of();
    }

    /**
     * Whether the studio BC accepts {@code studioId} as an id at all. {@link #studio} answers empty for a malformed id
     * too; a caller that deletes on "empty" (the studio reconcile, TD-024) must not read that as an ended studio.
     */
    boolean wellFormed(String studioId);

    /** An active studio by id, empty when there is none (an empty slot, a revoked or unknown studio). */
    Optional<StudioRef> studio(String studioId);

    /** Whether this member is a regular; owners are checked from StudioRef without another lookup. */
    boolean isRegular(String studioId, MemberId member);

    /**
     * What playback needs to know about a studio.
     *
     * @param owner null for a public studio
     */
    record StudioRef(StudioKindView kind, @Nullable MemberId owner) {}
}
