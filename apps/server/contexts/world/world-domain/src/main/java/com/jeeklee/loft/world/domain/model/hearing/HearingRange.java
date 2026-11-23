package com.jeeklee.loft.world.domain.model.hearing;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.world.domain.service.MovementRules;

/**
 * How far voice carries in the open (Ruling R1), in world pixels between feet: someone starts being heard within
 * {@code enterPx} and stays heard until farther than {@code leavePx}. The gap is hysteresis, so walking along the
 * edge does not flap the subscription.
 *
 * <p>{@code fullGainPx} does not decide who is heard: it is shipped to the client with each audible set ({@code
 * VoiceAudibleSet.full_gain_radius_px}), which plays a voice at gain 1 up to it and fades it to 0 at {@code leavePx}.
 *
 * @param fullGainPx gain 1 at or within this distance (2 tiles = 64 px)
 * @param enterPx start hearing at or within this distance (5 tiles = 160 px)
 * @param leavePx keep hearing at or within this distance (6 tiles = 192 px)
 */
@CheckReturnValue
public record HearingRange(double fullGainPx, double enterPx, double leavePx) {

    public HearingRange {
        if (fullGainPx < 0 || fullGainPx > enterPx || !(enterPx > 0) || leavePx < enterPx) {
            throw new IllegalArgumentException("Hearing range needs 0 <= full gain <= enter <= leave, enter > 0");
        }
    }

    public static HearingRange defaults() {
        int tile = MovementRules.TILE_SIZE_PX;
        return new HearingRange(2.0 * tile, 5.0 * tile, 6.0 * tile);
    }
}
