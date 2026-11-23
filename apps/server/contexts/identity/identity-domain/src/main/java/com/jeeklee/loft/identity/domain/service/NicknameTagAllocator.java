package com.jeeklee.loft.identity.domain.service;

import com.jeeklee.loft.identity.domain.exception.IdentityErrorCode;
import com.jeeklee.loft.identity.domain.model.user.NicknameTag;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.Set;
import java.util.function.IntUnaryOperator;

/**
 * Picks a free tag for a nickname name: up to {@value #RANDOM_ATTEMPTS} random tries, then the smallest free tag,
 * else {@code IDN-003}. Keeping a user's existing tag is the caller's decision.
 */
public final class NicknameTagAllocator {

    public static final int RANDOM_ATTEMPTS = 20;

    /**
     * Returns a tag not in {@code taken}.
     *
     * @param taken tags already used with the same name key
     * @param randomBelow returns a uniformly random int in {@code [0, bound)}
     */
    public NicknameTag allocate(Set<NicknameTag> taken, IntUnaryOperator randomBelow) {
        for (int i = 0; i < RANDOM_ATTEMPTS; i++) {
            NicknameTag candidate = NicknameTag.of(randomBelow.applyAsInt(NicknameTag.COUNT));
            if (!taken.contains(candidate)) {
                return candidate;
            }
        }
        for (int n = 0; n < NicknameTag.COUNT; n++) {
            NicknameTag candidate = NicknameTag.of(n);
            if (!taken.contains(candidate)) {
                return candidate;
            }
        }
        throw ExceptionCreator.create(IdentityErrorCode.NICKNAME_TAGS_EXHAUSTED);
    }
}
