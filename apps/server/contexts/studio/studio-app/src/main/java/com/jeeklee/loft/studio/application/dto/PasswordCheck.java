package com.jeeklee.loft.studio.application.dto;

import com.jeeklee.loft.studio.application.service.StudioAccessService;

/**
 * Result of {@link StudioAccessService#checkPassword}. Never carries the password. The world actor admits a
 * guest only with an {@link Ok} whose {@code lockVersion} still matches the studio's current lock state.
 */
public sealed interface PasswordCheck {
    record Banned(int retryAfterMinutes) implements PasswordCheck {}

    record Privileged() implements PasswordCheck {}

    record Required() implements PasswordCheck {}

    /** Right password for the lock state {@code lockVersion}. */
    record Ok(long lockVersion) implements PasswordCheck {}

    /** Wrong password (counted towards the limit). */
    record Wrong() implements PasswordCheck {}

    /** Too many wrong passwords for this (studio, user) lately: {@code STU-004}. Not checked, not counted. */
    record RateLimited() implements PasswordCheck {}

    /** The studio is open: no password needed. */
    record NotLocked() implements PasswordCheck {}

    /** No such active studio. */
    record NotFound() implements PasswordCheck {}
}
