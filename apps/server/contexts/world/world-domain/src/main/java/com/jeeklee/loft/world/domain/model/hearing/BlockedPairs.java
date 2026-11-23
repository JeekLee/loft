package com.jeeklee.loft.world.domain.model.hearing;

import com.jeeklee.loft.world.domain.model.common.ParticipantId;

/**
 * Who must not hear or see each other (Ruling R8: a block is mutual). Implementations answer for the unordered pair:
 * {@code blocked(a, b) == blocked(b, a)}, true when either one blocked the other. The hearing rule still asks both
 * ways round, so a one-sided implementation cannot leak.
 */
@FunctionalInterface
public interface BlockedPairs {

    BlockedPairs NONE = (a, b) -> false;

    boolean blocked(ParticipantId a, ParticipantId b);
}
