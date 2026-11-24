package com.jeeklee.loft.identity.infrastructure.mapper;

import com.jeeklee.loft.identity.domain.model.user.AvatarAppearance;
import com.jeeklee.loft.identity.domain.model.user.Nickname;
import com.jeeklee.loft.identity.domain.model.user.NicknameName;
import com.jeeklee.loft.identity.domain.model.user.NicknameTag;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.identity.infrastructure.entity.UserJpaEntity;
import org.jspecify.annotations.Nullable;

/** Hand-written conversion between the domain {@link User} and {@link UserJpaEntity}. */
public final class UserEntityMapper {

    private UserEntityMapper() {}

    public static UserJpaEntity toEntity(User user) {
        @Nullable Nickname nickname = user.nickname().orElse(null);
        @Nullable AvatarAppearance avatar = user.avatar().orElse(null);
        return new UserJpaEntity(
                user.id().value(),
                user.googleSubject(),
                user.email(),
                user.role(),
                nickname == null ? null : nickname.name().value(),
                nickname == null ? null : nickname.name().key(),
                nickname == null ? null : nickname.tag().value(),
                avatar == null ? null : avatar.skin(),
                avatar == null ? null : avatar.hairStyle(),
                avatar == null ? null : avatar.hairColor(),
                avatar == null ? null : avatar.outfit(),
                avatar == null ? null : avatar.accessory(),
                user.createdAt(),
                user.lastLoginAt(),
                user.version());
    }

    public static User toDomain(UserJpaEntity entity) {
        Long version = entity.version();
        if (version == null) {
            throw new IllegalStateException("Stored user without a version: " + entity.id());
        }
        return User.restore(
                new UserId(entity.id()),
                entity.googleSubject(),
                entity.email(),
                entity.role(),
                nickname(entity.nicknameName(), entity.nicknameTag()),
                avatar(entity),
                entity.createdAt(),
                entity.lastLoginAt(),
                version);
    }

    /**
     * The stored look as is, without checking the ids against the manifest: an id a later manifest dropped is
     * resolved to the default by readers ({@code AvatarService.resolve}), so such a row still loads (ruling R11).
     */
    private static @Nullable AvatarAppearance avatar(UserJpaEntity entity) {
        String skin = entity.avatarSkin();
        String hairStyle = entity.avatarHairStyle();
        String hairColor = entity.avatarHairColor();
        String outfit = entity.avatarOutfit();
        String accessory = entity.avatarAccessory();
        if (skin == null || hairStyle == null || hairColor == null || outfit == null || accessory == null) {
            return null; // V5's all-or-none check keeps the five together
        }
        return new AvatarAppearance(skin, hairStyle, hairColor, outfit, accessory);
    }

    private static @Nullable Nickname nickname(@Nullable String name, @Nullable String tag) {
        if (name == null || tag == null) {
            return null; // V2's all-or-none check keeps name and tag together
        }
        // Stored names were normalized and validated on save, so NicknameName.of returns the same value. Kept on
        // purpose: a corrupt row fails loudly instead of entering the domain unchecked. RISK: tightening the
        // nickname rules makes users with now-invalid stored names unloadable (login, /api/me break) — ship such a
        // change with a data migration, or add a non-validating NicknameName restore path first.
        return new Nickname(NicknameName.of(name), NicknameTag.parse(tag));
    }
}
