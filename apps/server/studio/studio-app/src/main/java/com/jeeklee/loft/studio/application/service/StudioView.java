package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.domain.model.FloorSlot;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.Studio;
import com.jeeklee.loft.studio.domain.model.StudioId;
import com.jeeklee.loft.studio.domain.model.StudioIntro;
import com.jeeklee.loft.studio.domain.model.StudioKind;
import com.jeeklee.loft.studio.domain.model.StudioName;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * What other code may know about an active studio: everything but the lock hash.
 *
 * @param ownerId null for a public studio
 * @param lockVersion the lock state an entry grant must match (see {@link Studio#lockVersion()})
 */
public record StudioView(
        StudioId studioId,
        StudioKind kind,
        FloorSlot location,
        StudioName name,
        StudioIntro intro,
        @Nullable MemberId ownerId,
        boolean locked,
        long lockVersion,
        Instant allocatedAt) {

    public static StudioView of(Studio studio) {
        return new StudioView(
                studio.id(),
                studio.kind(),
                studio.location(),
                studio.name(),
                studio.intro(),
                studio.owner(),
                studio.locked(),
                studio.lockVersion(),
                studio.allocatedAt());
    }
}
