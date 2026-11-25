package com.jeeklee.loft.studio.application.dto;

import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.StudioIntro;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.DoorIntro;
import com.jeeklee.loft.studio.domain.model.studio.DoorPlateColor;
import com.jeeklee.loft.studio.domain.model.studio.FloorSlot;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioDesign;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.studio.domain.model.studio.StudioKind;
import java.time.Instant;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * What other code may know about an active studio: everything but the lock hash.
 *
 * @param ownerId null for a public studio
 * @param lockVersion the lock state an entry grant must match (see {@link Studio#lockVersion()})
 */
public record StudioView(
        @NonNull StudioId studioId,
        @NonNull StudioKind kind,
        @NonNull FloorSlot location,
        @NonNull StudioName name,
        @NonNull StudioIntro intro,
        @Nullable MemberId ownerId,
        boolean locked,
        long lockVersion,
        @NonNull Instant allocatedAt,
        @Nullable DoorPlateColor plateColor,
        @NonNull DoorIntro doorIntro,
        long doorPhotoVersion,
        @NonNull StudioDesign design,
        long announcementsRevision) {
    public StudioView(
            StudioId studioId,
            StudioKind kind,
            FloorSlot location,
            StudioName name,
            StudioIntro intro,
            @Nullable MemberId ownerId,
            boolean locked,
            long lockVersion,
            Instant allocatedAt,
            @Nullable DoorPlateColor plateColor,
            DoorIntro doorIntro,
            long doorPhotoVersion,
            StudioDesign design) {
        this(
                studioId,
                kind,
                location,
                name,
                intro,
                ownerId,
                locked,
                lockVersion,
                allocatedAt,
                plateColor,
                doorIntro,
                doorPhotoVersion,
                design,
                0);
    }

    public StudioView(
            StudioId studioId,
            StudioKind kind,
            FloorSlot location,
            StudioName name,
            StudioIntro intro,
            @Nullable MemberId ownerId,
            boolean locked,
            long lockVersion,
            Instant allocatedAt) {
        this(
                studioId,
                kind,
                location,
                name,
                intro,
                ownerId,
                locked,
                lockVersion,
                allocatedAt,
                null,
                DoorIntro.of(""),
                0);
    }

    public StudioView(
            StudioId studioId,
            StudioKind kind,
            FloorSlot location,
            StudioName name,
            StudioIntro intro,
            @Nullable MemberId ownerId,
            boolean locked,
            long lockVersion,
            Instant allocatedAt,
            @Nullable DoorPlateColor plateColor,
            DoorIntro doorIntro,
            long doorPhotoVersion) {
        this(
                studioId,
                kind,
                location,
                name,
                intro,
                ownerId,
                locked,
                lockVersion,
                allocatedAt,
                plateColor,
                doorIntro,
                doorPhotoVersion,
                StudioDesign.DEFAULT);
    }

    public StudioView withAnnouncementsRevision(long revision) {
        return new StudioView(
                studioId,
                kind,
                location,
                name,
                intro,
                ownerId,
                locked,
                lockVersion,
                allocatedAt,
                plateColor,
                doorIntro,
                doorPhotoVersion,
                design,
                revision);
    }

    public StudioView withDesign(StudioDesign next) {
        return new StudioView(
                studioId,
                kind,
                location,
                name,
                intro,
                ownerId,
                locked,
                lockVersion,
                allocatedAt,
                plateColor,
                doorIntro,
                doorPhotoVersion,
                next,
                announcementsRevision);
    }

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
                studio.allocatedAt(),
                studio.plateColor(),
                studio.doorIntro(),
                studio.doorPhoto() == null ? 0 : studio.doorPhotoVersion(),
                studio.design());
    }
}
