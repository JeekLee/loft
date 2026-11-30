package com.jeeklee.loft.social.infrastructure.external.identity;

import com.jeeklee.loft.identity.api.internal.MemberDirectory;
import com.jeeklee.loft.identity.api.internal.MemberDirectory.MemberData;
import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.social.application.port.SocialMembers;
import com.jeeklee.loft.social.domain.model.common.UserId;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class IdentitySocialMembers implements SocialMembers {
    private final MemberDirectory memberDirectory;

    public Optional<Member> find(UserId id) {
        return memberDirectory
                .findById(id.toString())
                .filter(MemberData::onboarded)
                .map(this::member);
    }

    @Override
    public Optional<Nickname> onboardedNickname(UserId id) {
        return memberDirectory
                .findById(id.toString())
                .filter(MemberData::onboarded)
                .flatMap(MemberData::nicknameIfSet)
                .map(n -> new Nickname(n.name(), n.tag()));
    }

    @Override
    public Optional<UserId> account(UserId id) {
        return memberDirectory.findById(id.toString()).map(user -> UserId.of(user.id()));
    }

    @Override
    public java.util.Map<UserId, Nickname> nicknames(java.util.Collection<UserId> ids) {
        var found = memberDirectory.findAllById(
                ids.stream().map(id -> id.toString()).toList());
        java.util.Map<UserId, Nickname> result = new java.util.HashMap<>();
        found.forEach(user ->
                user.nicknameIfSet().ifPresent(n -> result.put(UserId.of(user.id()), new Nickname(n.name(), n.tag()))));
        return result;
    }

    @Override
    public Optional<UserId> resolve(@Nullable UserId id, @Nullable String handle) {
        if (id != null) return memberDirectory.onboardedUserId(id.toString()).map(found -> UserId.of(found));
        String[] parts = java.util.Objects.requireNonNull(handle).split("#", -1);
        if (parts.length != 2) throw new InvalidHandle();
        String name, tag;
        try {
            name = memberDirectory.nicknameName(parts[0]);
            tag = memberDirectory.nicknameTag(parts[1]);
        } catch (AbstractException | IllegalArgumentException e) {
            throw new InvalidHandle();
        }
        return memberDirectory.exactOnboardedUserId(name, tag).map(found -> UserId.of(found));
    }

    private Member member(MemberData u) {
        var n = u.nicknameIfSet().orElseThrow();
        var a = memberDirectory.resolveAvatar(u.avatarIfSet().orElseThrow());
        return new Member(
                u.id(),
                n.name(),
                n.tag(),
                new Avatar(a.skin(), a.hairStyle(), a.hairColor(), a.outfit(), a.accessory()));
    }
}
