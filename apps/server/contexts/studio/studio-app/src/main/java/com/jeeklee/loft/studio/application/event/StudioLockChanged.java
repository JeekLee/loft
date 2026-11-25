package com.jeeklee.loft.studio.application.event;

import com.jeeklee.loft.studio.domain.model.studio.StudioId;

/** The owner locked, changed the lock of, or unlocked a studio; entry grants from an older {@code lockVersion} are void. Consume AFTER_COMMIT. */
public record StudioLockChanged(StudioId studioId, boolean locked, long lockVersion) {
    public String studioIdValue() {
        return studioId.value();
    }
}
