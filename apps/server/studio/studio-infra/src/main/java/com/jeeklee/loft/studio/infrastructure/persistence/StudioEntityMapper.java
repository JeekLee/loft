package com.jeeklee.loft.studio.infrastructure.persistence;

import com.jeeklee.loft.studio.domain.model.DoorIntro;
import com.jeeklee.loft.studio.domain.model.DoorPhoto;
import com.jeeklee.loft.studio.domain.model.FloorSlot;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.Studio;
import com.jeeklee.loft.studio.domain.model.StudioId;
import com.jeeklee.loft.studio.domain.model.StudioIntro;
import com.jeeklee.loft.studio.domain.model.StudioName;
import org.jspecify.annotations.Nullable;

/** Hand-written conversion between the domain {@link Studio} and {@link StudioJpaEntity}. */
final class StudioEntityMapper {

    private StudioEntityMapper() {}

    static StudioJpaEntity toEntity(Studio studio) {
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

    static Studio toDomain(StudioJpaEntity entity) {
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
