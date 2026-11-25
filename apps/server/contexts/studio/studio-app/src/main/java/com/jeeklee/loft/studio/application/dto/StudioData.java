package com.jeeklee.loft.studio.application.dto;

import java.time.Instant;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/** Public studio information expressed without domain values. */
public record StudioData(
        @NonNull String studioId,
        @NonNull String kind,
        int floor,
        int slot,
        @NonNull String name,
        @NonNull String intro,
        @Nullable String ownerId,
        boolean locked,
        @NonNull Instant allocatedAt,
        @Nullable String plateColor,
        @NonNull String doorIntro,
        long doorPhotoVersion,
        @NonNull String design,
        long lockVersion,
        long announcementsRevision) {
    public static StudioData of(StudioView s) {
        return new StudioData(
                s.studioId().value(),
                s.kind().name(),
                s.location().floor().value(),
                s.location().slot().value(),
                s.name().value(),
                s.intro().value(),
                s.ownerId() == null ? null : s.ownerId().value(),
                s.locked(),
                s.allocatedAt(),
                s.plateColor() == null ? null : s.plateColor().name(),
                s.doorIntro().value(),
                s.doorPhotoVersion(),
                s.design().id(),
                s.lockVersion(),
                s.announcementsRevision());
    }
}
