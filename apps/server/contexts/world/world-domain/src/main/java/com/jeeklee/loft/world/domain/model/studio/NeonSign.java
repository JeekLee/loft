package com.jeeklee.loft.world.domain.model.studio;

/** Door display, owned by world after playback's stable-state feed. */
public enum NeonSign {
    OFF,
    LISTEN,
    LIVE;

    public static NeonSign of(String value) {
        return valueOf(value);
    }
}
