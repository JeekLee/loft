package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.domain.model.studio.NeonSign;

/** Inbound feed: only enqueue a world actor command. */
public interface StudioSigns {
    void set(String studioId, NeonSign sign);

    default void setName(String studioId, String sign) {
        set(studioId, NeonSign.of(sign));
    }
}
