package com.jeeklee.loft.identity.domain.model;

import java.time.Instant;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** A Loft account, created on the first Google login. Onboarded once it has a nickname. */
public final class User {

    private final UserId id;
    private final String googleSubject;
    private String email;
    private Role role;
    private @Nullable Nickname nickname;
    private final Instant createdAt;
    private Instant lastLoginAt;
    private final @Nullable Long version;

    private User(
            UserId id,
            String googleSubject,
            String email,
            Role role,
            @Nullable Nickname nickname,
            Instant createdAt,
            Instant lastLoginAt,
            @Nullable Long version) {
        this.id = id;
        this.googleSubject = googleSubject;
        this.email = email;
        this.role = role;
        this.nickname = nickname;
        this.createdAt = createdAt;
        this.lastLoginAt = lastLoginAt;
        this.version = version;
    }

    /** A new account for {@code account}: role {@link Role#USER}, no nickname yet. */
    public static User register(UserId id, GoogleAccount account, Instant now) {
        return new User(id, account.subject(), account.email(), Role.USER, null, now, now, null);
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
        return new User(id, googleSubject, email, role, nickname, createdAt, lastLoginAt, version);
    }

    /** Another login of the same Google account: keeps the email current. */
    public void recordLogin(GoogleAccount account, Instant now) {
        if (!googleSubject.equals(account.subject())) {
            throw new IllegalArgumentException("Login of another Google account");
        }
        this.email = account.email();
        this.lastLoginAt = now;
    }

    /** Makes this user a service admin. Idempotent. */
    public void promoteToAdmin() {
        this.role = Role.ADMIN;
    }

    /** Sets or changes the nickname; uniqueness of (name key, tag) is checked by the caller and the store. */
    public void setNickname(Nickname nickname) {
        this.nickname = nickname;
    }

    public UserId id() {
        return id;
    }

    public String googleSubject() {
        return googleSubject;
    }

    public String email() {
        return email;
    }

    public Role role() {
        return role;
    }

    public Optional<Nickname> nickname() {
        return Optional.ofNullable(nickname);
    }

    /** True once the user has picked a nickname. */
    public boolean onboarded() {
        return nickname != null;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant lastLoginAt() {
        return lastLoginAt;
    }

    /**
     * Optimistic-lock version of the stored state this object was loaded from; null until first saved. Opaque to
     * the domain: only persistence adapters read it (a save from a stale version fails).
     */
    public @Nullable Long version() {
        return version;
    }
}
