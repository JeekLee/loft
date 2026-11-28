package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.shared.exception.ErrorCode;
import org.jspecify.annotations.Nullable;

/** Destination authorization remains with social and studio. */
public interface VisitTargets {
    Target friend(String user, String friend);

    Target gathering(String gathering);

    record Target(@Nullable String studioId, @Nullable ErrorCode refusal) {}
}
