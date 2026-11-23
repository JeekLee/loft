package com.jeeklee.loft.moderation.application.event;

import com.jeeklee.loft.moderation.domain.model.common.MemberId;

/**
 * Published when {@code blocker} starts blocking {@code blocked} (not when the block already existed). Published inside
 * the use case's transaction: consumers (the world actor, M3 V5) use {@code
 * @TransactionalEventListener(phase = AFTER_COMMIT)} so a rolled-back block changes nothing.
 */
public record UserBlocked(MemberId blocker, MemberId blocked) {}
