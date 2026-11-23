package com.jeeklee.loft.message.application.port;

import com.jeeklee.loft.message.domain.model.common.UserId;
import java.util.Optional;

/** Identity facts for messages: onboarded accounts only (a deleted account is simply absent). */
public interface MessageMembers {
    record Member(String displayName, String tag) {}

    Optional<Member> find(UserId user);

    /**
     * Exact {@code 이름#1234} lookup with identity's handle normalisation; never a prefix or partial match.
     *
     * @throws com.jeeklee.loft.shared.exception.AbstractException {@code MSG-010} for a malformed handle
     */
    Optional<UserId> findByHandle(String handle);
}
