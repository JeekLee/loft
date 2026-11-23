package com.jeeklee.loft.studio.application.port;

import com.jeeklee.loft.studio.domain.model.studio.StudioPassword;

/**
 * One-way hashing of studio lock passwords (BCrypt in {@code studio-infra}). Slow on purpose: never call it on the
 * world actor's thread (ADR-0010).
 */
public interface PasswordHasher {

    /** A salted hash of {@code password}, safe to store. */
    String hash(StudioPassword password);

    /** True if {@code password} is the one {@code hash} was made from. */
    boolean matches(StudioPassword password, String hash);
}
