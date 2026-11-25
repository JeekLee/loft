package com.jeeklee.loft.identity.domain.model.user;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.time.Instant;
import java.util.Optional;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * A Loft account, created on the first Google login. Onboarded once it has a nickname and an avatar.
 *
 * <p>Immutable: every state change returns a new {@code User}, which the caller saves. Build one with
 * {@link #register} (new account) or {@link #restore} (persistence adapters).
 *
 * @param nickname empty until the user picks a nickname
 * @param avatar empty until the user picks an avatar look; may hold ids a later manifest dropped (see {@link
 *     AvatarAppearance})
 * @param version optimistic-lock version of the stored state this object was loaded from; null until first saved.
 *     Opaque to the domain: only persistence adapters read it (a save from a stale version fails). State changes
 *     keep it.
 */
@CheckReturnValue
public record User(
        @NonNull UserId id,
        @NonNull String googleSubject,
        @NonNull String email,
        @NonNull Role role,
        @Nullable Nickname nickname,
        @Nullable AvatarAppearance avatar,
        @NonNull Instant createdAt,
        @NonNull Instant lastLoginAt,
        @Nullable Long version) {

    /** A new account for {@code account}: role {@link Role#USER}, no nickname or avatar yet. */
    public static User register(UserId id, GoogleAccount account, Instant now) {
        return new User(id, account.subject(), account.email(), Role.USER, null, null, now, now, null);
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
            @Nullable AvatarAppearance avatar,
            Instant createdAt,
            Instant lastLoginAt,
            long version) {
        return new User(id, googleSubject, email, role, nickname, avatar, createdAt, lastLoginAt, version);
    }

    /** The nickname, if onboarding has reached that step. */
    public Optional<Nickname> nicknameIfSet() {
        return Optional.ofNullable(nickname);
    }

    /** The avatar, if onboarding has reached that step. */
    public Optional<AvatarAppearance> avatarIfSet() {
        return Optional.ofNullable(avatar);
    }

    /** Another login of the same Google account: keeps the email current. */
    public User recordLogin(GoogleAccount account, Instant now) {
        if (!googleSubject.equals(account.subject())) {
            throw new IllegalArgumentException("Login of another Google account");
        }
        return new User(id, googleSubject, account.email(), role, nickname, avatar, createdAt, now, version);
    }

    /** Makes this user a service admin. Idempotent. */
    public User promoteToAdmin() {
        return new User(id, googleSubject, email, Role.ADMIN, nickname, avatar, createdAt, lastLoginAt, version);
    }

    /** Sets or changes the nickname; uniqueness of (name key, tag) is checked by the caller and the store. */
    public User changeNickname(@NonNull Nickname nickname) {
        return new User(id, googleSubject, email, role, nickname, avatar, createdAt, lastLoginAt, version);
    }

    /** Sets or changes the avatar look; that its ids exist in the manifest is checked by the caller. */
    public User changeAvatar(@NonNull AvatarAppearance avatar) {
        return new User(id, googleSubject, email, role, nickname, avatar, createdAt, lastLoginAt, version);
    }

    /** The next missing onboarding step: nickname first, then avatar. */
    public OnboardingStep onboardingStep() {
        if (nickname == null) {
            return OnboardingStep.NICKNAME;
        }
        return avatar == null ? OnboardingStep.AVATAR : OnboardingStep.COMPLETE;
    }

    /** True once the user has picked a nickname and an avatar (M2 W4): only then may it enter the building. */
    public boolean onboarded() {
        return onboardingStep() == OnboardingStep.COMPLETE;
    }

    /** Id, role and onboarding only: never the email or Google subject (personal data must not reach logs). */
    @Override
    public String toString() {
        return "User[id=" + id.value() + ", role=" + role + ", onboarded=" + onboarded() + ", version=" + version + "]";
    }
}
