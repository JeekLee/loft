package com.jeeklee.loft.world.domain.model.studio;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import lombok.NonNull;

/**
 * One studio of the world's studio directory: what clients see ({@link StudioInfo}) plus the lock version the
 * actor compares a password check against (a check made before the lock changed no longer opens the door).
 */
@CheckReturnValue
public record StudioEntry(@NonNull StudioInfo info, long lockVersion) {

    public String studioId() {
        return info.studioId();
    }
}
