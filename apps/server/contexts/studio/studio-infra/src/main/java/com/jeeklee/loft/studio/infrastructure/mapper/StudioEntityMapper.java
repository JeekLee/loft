package com.jeeklee.loft.studio.infrastructure.mapper;

import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.StudioIntro;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.DoorIntro;
import com.jeeklee.loft.studio.domain.model.studio.DoorPhoto;
import com.jeeklee.loft.studio.domain.model.studio.FloorSlot;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.studio.infrastructure.entity.StudioJpaEntity;
import org.jspecify.annotations.Nullable;

/** Hand-written conversion between the domain {@link Studio} and {@link StudioJpaEntity}. */
public final class StudioEntityMapper {

    private StudioEntityMapper() {}

    public static StudioJpaEntity toEntity(Studio studio) {
        @Nullable MemberId owner = studio.owner();
        return new StudioJpaEntity(
                studio.id().value(),
                studio.kind(),
                studio.location().floor().value(),
                studio.location().slot().value(),
                studio.name().value(),
                studio.intro().value(),
                owner == null ? null : owner.value(),
                studio.lockHash(),
                studio.lockVersion(),
                studio.status(),
                studio.allocatedAt(),
                studio.endedAt(),
                studio.version(),
                studio.plateColor(),
                studio.doorIntro().value(),
                studio.doorPhoto() == null ? null : studio.doorPhoto().key(),
                studio.doorPhotoVersion(),
                studio.design());
    }

    public static Studio toDomain(StudioJpaEntity entity) {
        Long version = entity.version();
        if (version == null) {
            throw new IllegalStateException("Stored studio without a version: " + entity.id());
        }
        String owner = entity.ownerId();
        // Stored text passed the same rules on save; re-validating makes a corrupt row fail loudly.
        String photoKey = entity.doorPhotoKey();
        return new Studio(
                new StudioId(entity.id()),
                entity.kind(),
                FloorSlot.of(entity.floor(), entity.slot()),
                new StudioName(entity.name()),
                new StudioIntro(entity.intro()),
                owner == null ? null : new MemberId(owner),
                entity.lockHash(),
                entity.lockVersion(),
                entity.status(),
                entity.allocatedAt(),
                entity.endedAt(),
                version,
                entity.plateColor(),
                DoorIntro.of(entity.doorIntro()),
                photoKey == null ? null : new DoorPhoto(photoKey, entity.doorPhotoVersion()),
                entity.doorPhotoVersion(),
                entity.design());
    }
}
