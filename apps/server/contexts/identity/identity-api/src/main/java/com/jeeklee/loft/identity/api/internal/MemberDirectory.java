package com.jeeklee.loft.identity.api.internal;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** Primitive identity queries for context-owned outbound adapters. */
public interface MemberDirectory {
    Optional<MemberData> findById(String id);

    List<MemberData> findAllById(Collection<String> ids);

    Optional<MemberData> findExactNickname(String name, String tag);

    void requireExisting(String id);

    Optional<String> onboardedUserId(String id);

    Optional<String> exactOnboardedUserId(String name, String tag);

    String nicknameName(String name);

    String nicknameTag(String tag);

    MemberAvatar resolveAvatar(MemberAvatar avatar);

    record MemberData(
            String id,
            String role,
            @Nullable MemberNickname nickname,
            @Nullable MemberAvatar avatar,
            String onboarding) {
        public Optional<MemberNickname> nicknameIfSet() {
            return Optional.ofNullable(nickname);
        }

        public Optional<MemberAvatar> avatarIfSet() {
            return Optional.ofNullable(avatar);
        }

        public boolean onboarded() {
            return "COMPLETE".equals(onboarding);
        }
    }

    record MemberNickname(String name, String tag, String display) {}

    record MemberAvatar(String skin, String hairStyle, String hairColor, String outfit, String accessory) {}
}
