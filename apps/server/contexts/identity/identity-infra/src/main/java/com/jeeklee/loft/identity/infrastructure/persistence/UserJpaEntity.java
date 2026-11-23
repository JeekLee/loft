package com.jeeklee.loft.identity.infrastructure.persistence;

import com.jeeklee.loft.identity.domain.model.user.Role;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

/** Row of {@code loft.users} (Flyway V2, avatar columns V5). Converted to and from the domain {@code User} by {@link UserEntityMapper}. */
@Entity
@Table(name = "users")
class UserJpaEntity {

    @Id
    @Column(name = "id", length = 36)
    private String id;

    @Column(name = "google_subject", nullable = false, updatable = false)
    private String googleSubject;

    @Column(name = "email", nullable = false, length = 320)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 16)
    private Role role;

    @Column(name = "nickname_name", length = 64)
    private @Nullable String nicknameName;

    @Column(name = "nickname_key", length = 64)
    private @Nullable String nicknameKey;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "nickname_tag", length = 4)
    private @Nullable String nicknameTag;

    @Column(name = "avatar_skin", length = 32)
    private @Nullable String avatarSkin;

    @Column(name = "avatar_hair_style", length = 32)
    private @Nullable String avatarHairStyle;

    @Column(name = "avatar_hair_color", length = 32)
    private @Nullable String avatarHairColor;

    @Column(name = "avatar_outfit", length = 32)
    private @Nullable String avatarOutfit;

    @Column(name = "avatar_accessory", length = 32)
    private @Nullable String avatarAccessory;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "last_login_at", nullable = false)
    private Instant lastLoginAt;

    /** Null for a user never saved: Spring Data then persists instead of merging. */
    @Version
    @Column(name = "version", nullable = false)
    private @Nullable Long version;

    @SuppressWarnings("NullAway.Init") // JPA only
    protected UserJpaEntity() {}

    UserJpaEntity(
            String id,
            String googleSubject,
            String email,
            Role role,
            @Nullable String nicknameName,
            @Nullable String nicknameKey,
            @Nullable String nicknameTag,
            @Nullable String avatarSkin,
            @Nullable String avatarHairStyle,
            @Nullable String avatarHairColor,
            @Nullable String avatarOutfit,
            @Nullable String avatarAccessory,
            Instant createdAt,
            Instant lastLoginAt,
            @Nullable Long version) {
        this.id = id;
        this.googleSubject = googleSubject;
        this.email = email;
        this.role = role;
        this.nicknameName = nicknameName;
        this.nicknameKey = nicknameKey;
        this.nicknameTag = nicknameTag;
        this.avatarSkin = avatarSkin;
        this.avatarHairStyle = avatarHairStyle;
        this.avatarHairColor = avatarHairColor;
        this.avatarOutfit = avatarOutfit;
        this.avatarAccessory = avatarAccessory;
        this.createdAt = createdAt;
        this.lastLoginAt = lastLoginAt;
        this.version = version;
    }

    String id() {
        return id;
    }

    String googleSubject() {
        return googleSubject;
    }

    String email() {
        return email;
    }

    Role role() {
        return role;
    }

    @Nullable
    String nicknameName() {
        return nicknameName;
    }

    @Nullable
    String nicknameKey() {
        return nicknameKey;
    }

    @Nullable
    String nicknameTag() {
        return nicknameTag;
    }

    @Nullable
    String avatarSkin() {
        return avatarSkin;
    }

    @Nullable
    String avatarHairStyle() {
        return avatarHairStyle;
    }

    @Nullable
    String avatarHairColor() {
        return avatarHairColor;
    }

    @Nullable
    String avatarOutfit() {
        return avatarOutfit;
    }

    @Nullable
    String avatarAccessory() {
        return avatarAccessory;
    }

    Instant createdAt() {
        return createdAt;
    }

    Instant lastLoginAt() {
        return lastLoginAt;
    }

    @Nullable
    Long version() {
        return version;
    }
}
