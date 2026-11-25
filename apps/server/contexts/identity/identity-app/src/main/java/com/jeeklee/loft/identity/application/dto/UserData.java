package com.jeeklee.loft.identity.application.dto;

import com.jeeklee.loft.identity.domain.model.user.*;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/** Immutable application boundary: domain objects never escape into presentation. */
public record UserData(
        @NonNull String id,
        @NonNull String email,
        @NonNull String role,
        @Nullable NicknameData nickname,
        @Nullable AvatarData avatar,
        @NonNull String onboarding) {
    public java.util.Optional<NicknameData> nicknameIfSet() {
        return java.util.Optional.ofNullable(nickname);
    }

    public java.util.Optional<AvatarData> avatarIfSet() {
        return java.util.Optional.ofNullable(avatar);
    }

    public boolean onboarded() {
        return "COMPLETE".equals(onboarding);
    }

    public static UserData of(User user) {
        return new UserData(
                user.id().value(),
                user.email(),
                user.role().name(),
                user.nicknameIfSet().map(NicknameData::of).orElse(null),
                user.avatarIfSet().map(AvatarData::of).orElse(null),
                user.onboardingStep().name());
    }

    public record NicknameData(
            @NonNull String name,
            @NonNull String tag,
            @NonNull String display) {
        static NicknameData of(Nickname n) {
            return new NicknameData(n.name().value(), n.tag().value(), n.display());
        }
    }

    public record AvatarData(
            @NonNull String skin,
            @NonNull String hairStyle,
            @NonNull String hairColor,
            @NonNull String outfit,
            @NonNull String accessory) {
        public static AvatarData of(AvatarAppearance a) {
            return new AvatarData(a.skin(), a.hairStyle(), a.hairColor(), a.outfit(), a.accessory());
        }
    }
}
