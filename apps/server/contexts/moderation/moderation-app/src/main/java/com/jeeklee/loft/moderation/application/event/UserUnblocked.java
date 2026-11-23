package com.jeeklee.loft.moderation.application.event;

import com.jeeklee.loft.moderation.domain.model.common.MemberId;

/**
 * Published when {@code blocker} stops blocking {@code blocked} (not when there was no block). Consumed like {@link
 * UserBlocked}: {@code @TransactionalEventListener(phase = AFTER_COMMIT)}. The cleanup after an account deletion
 * publishes nothing: the deleted user leaves the world anyway.
 */
public record UserUnblocked(MemberId blocker, MemberId blocked) {}
