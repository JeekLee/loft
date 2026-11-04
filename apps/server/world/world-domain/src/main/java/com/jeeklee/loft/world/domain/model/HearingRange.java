package com.jeeklee.loft.world.domain.model;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.world.domain.service.MovementRules;

/**
 * How far voice carries in the open (Ruling R1), in world pixels between feet: someone starts being heard within
 * {@code enterPx} and stays heard until farther than {@code leavePx}. The gap is hysteresis, so walking along the
 * edge does not flap the subscription.
 *
 * @param enterPx start hearing at or within this distance (5 tiles = 160 px)
 * @param leavePx keep hearing at or within this distance (6 tiles = 192 px)
 */
@CheckReturnValue
public record HearingRange(double enterPx, double leavePx) {

    public HearingRange {
        if (!(enterPx > 0) || leavePx < enterPx) {
            throw new IllegalArgumentException("Hearing range needs 0 < enter <= leave");
        }
    }

    public static HearingRange defaults() {
        return new HearingRange(5.0 * MovementRules.TILE_SIZE_PX, 6.0 * MovementRules.TILE_SIZE_PX);
    }
}
