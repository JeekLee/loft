package com.jeeklee.loft.identity.domain.model;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * A Loft account, created on the first Google login. Onboarded once it has a nickname.
 *
 * <p>Immutable: every state change returns a new {@code User}, which the caller saves. Build one with
 * {@link #register} (new account) or {@link #restore} (persistence adapters).
 *
 * @param nickname empty until the user picks a nickname
 * @param version optimistic-lock version of the stored state this object was loaded from; null until first saved.
 *     Opaque to the domain: only persistence adapters read it (a save from a stale version fails). State changes
 *     keep it.
 */
@CheckReturnValue
public record User(
        UserId id,
        String googleSubject,
        String email,
        Role role,
        Optional<Nickname> nickname,
        Instant createdAt,
        Instant lastLoginAt,
        @Nullable Long version) {

    public User {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(googleSubject, "googleSubject");
        Objects.requireNonNull(email, "email");
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(nickname, "nickname");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(lastLoginAt, "lastLoginAt");
    }

    /** A new account for {@code account}: role {@link Role#USER}, no nickname yet. */
    public static User register(UserId id, GoogleAccount account, Instant now) {
        return new User(id, account.subject(), account.email(), Role.USER, Optional.empty(), now, now, null);
    }

    /**
     * Rebuilds a stored user (persistence adapters only).
     *
     * @param version the store's optimistic-lock version, carried so that saving a stale copy is rejected
     */
    public static User restore(
            UserId id,
            String googleSubject,
            String email,
            Role role,
            @Nullable Nickname nickname,
            Instant createdAt,
            Instant lastLoginAt,
            long version) {
        return new User(id, googleSubject, email, role, Optional.ofNullable(nickname), createdAt, lastLoginAt, version);
    }

    /** Another login of the same Google account: keeps the email current. */
    public User recordLogin(GoogleAccount account, Instant now) {
        if (!googleSubject.equals(account.subject())) {
            throw new IllegalArgumentException("Login of another Google account");
        }
        return new User(id, googleSubject, account.email(), role, nickname, createdAt, now, version);
    }

    /** Makes this user a service admin. Idempotent. */
    public User promoteToAdmin() {
        return new User(id, googleSubject, email, Role.ADMIN, nickname, createdAt, lastLoginAt, version);
    }

    /** Sets or changes the nickname; uniqueness of (name key, tag) is checked by the caller and the store. */
    public User changeNickname(Nickname nickname) {
        return new User(id, googleSubject, email, role, Optional.of(nickname), createdAt, lastLoginAt, version);
    }

    /** True once the user has picked a nickname. */
    public boolean onboarded() {
        return nickname.isPresent();
    }

    /** Id, role and onboarding only: never the email or Google subject (personal data must not reach logs). */
    @Override
    public String toString() {
        return "User[id=" + id.value() + ", role=" + role + ", onboarded=" + onboarded() + ", version=" + version + "]";
    }
}
