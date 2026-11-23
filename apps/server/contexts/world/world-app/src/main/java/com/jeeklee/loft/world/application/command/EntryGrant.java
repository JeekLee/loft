package com.jeeklee.loft.world.application.command;

/**
 * What the password check outside the actor found for an {@link WorldCommand.EnterStudio} (Ruling R4: BCrypt never
 * runs on the actor thread). The actor only uses it when the studio is locked and the entrant is not its owner.
 */
public sealed interface EntryGrant {
    record Banned(int retryAfterMinutes) implements EntryGrant {}

    record Privileged() implements EntryGrant {}

    /** No password was given (or none was needed). */
    EntryGrant NONE = new None();

    EntryGrant PASSWORD_WRONG = new PasswordWrong();

    EntryGrant RATE_LIMITED = new RateLimited();

    record None() implements EntryGrant {}

    /**
     * The password matched the lock with {@code lockVersion}; it opens the door only while the studio is still at that
     * version (a lock changed in between needs a new check).
     */
    record PasswordOk(long lockVersion) implements EntryGrant {}

    record PasswordWrong() implements EntryGrant {}

    /** Too many wrong attempts for this studio and user (STU-004). */
    record RateLimited() implements EntryGrant {}
}
