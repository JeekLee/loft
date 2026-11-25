package com.jeeklee.loft.social.infrastructure.external.identity;

import com.jeeklee.loft.identity.application.dao.UserLookupDao;
import com.jeeklee.loft.identity.application.dto.UserData;
import com.jeeklee.loft.identity.application.service.AvatarService;
import com.jeeklee.loft.identity.application.service.UserQueries;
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
    private final UserQueries userQueries;
    private final AvatarService avatarService;
    private final UserLookupDao userLookupDao;

    public Optional<Member> find(UserId id) {
        return userQueries.findById(id.toString()).filter(UserData::onboarded).map(this::member);
    }

    @Override
    public Optional<Nickname> onboardedNickname(UserId id) {
        return userQueries
                .findById(id.toString())
                .filter(UserData::onboarded)
                .flatMap(UserData::nicknameIfSet)
                .map(n -> new Nickname(n.name(), n.tag()));
    }

    @Override
    public Optional<UserId> account(UserId id) {
        return userQueries.findById(id.toString()).map(user -> UserId.of(user.id()));
    }

    @Override
    public java.util.Map<UserId, Nickname> nicknames(java.util.Collection<UserId> ids) {
        var found =
                userQueries.findAllById(ids.stream().map(id -> id.toString()).toList());
        java.util.Map<UserId, Nickname> result = new java.util.HashMap<>();
        found.forEach(user ->
                user.nicknameIfSet().ifPresent(n -> result.put(UserId.of(user.id()), new Nickname(n.name(), n.tag()))));
        return result;
    }

    @Override
    public Optional<UserId> resolve(@Nullable UserId id, @Nullable String handle) {
        if (id != null) return userLookupDao.onboardedUserId(id.toString()).map(found -> UserId.of(found));
        String[] parts = java.util.Objects.requireNonNull(handle).split("#", -1);
        if (parts.length != 2) throw new InvalidHandle();
        String name, tag;
        try {
            name = UserQueries.nicknameName(parts[0]);
            tag = UserQueries.nicknameTag(parts[1]);
        } catch (AbstractException | IllegalArgumentException e) {
            throw new InvalidHandle();
        }
        return userLookupDao.exactOnboardedUserId(name, tag).map(found -> UserId.of(found));
    }

    private Member member(UserData u) {
        var n = u.nicknameIfSet().orElseThrow();
        var a = avatarService.resolveAvatar(u.avatarIfSet().orElseThrow());
        return new Member(
                u.id(),
                n.name(),
                n.tag(),
                new Avatar(a.skin(), a.hairStyle(), a.hairColor(), a.outfit(), a.accessory()));
    }
}
