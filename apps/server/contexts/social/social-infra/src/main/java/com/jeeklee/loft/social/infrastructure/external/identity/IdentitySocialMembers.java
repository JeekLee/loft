package com.jeeklee.loft.social.infrastructure.external.identity;

import com.jeeklee.loft.identity.application.dao.UserLookupDao;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.application.service.AvatarService;
import com.jeeklee.loft.identity.domain.model.user.NicknameName;
import com.jeeklee.loft.identity.domain.model.user.NicknameTag;
import com.jeeklee.loft.identity.domain.model.user.User;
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
    private final UserRepository userRepository;
    private final AvatarService avatarService;
    private final UserLookupDao userLookupDao;

    public Optional<Member> find(UserId id) {
        return userRepository
                .findById(new com.jeeklee.loft.identity.domain.model.user.UserId(id.toString()))
                .filter(User::onboarded)
                .map(this::member);
    }

    @Override
    public Optional<Nickname> onboardedNickname(UserId id) {
        return userRepository
                .findById(new com.jeeklee.loft.identity.domain.model.user.UserId(id.toString()))
                .filter(User::onboarded)
                .flatMap(User::nicknameIfSet)
                .map(n -> new Nickname(n.name().value(), n.tag().value()));
    }

    @Override
    public Optional<UserId> account(UserId id) {
        return userRepository
                .findById(new com.jeeklee.loft.identity.domain.model.user.UserId(id.toString()))
                .map(user -> UserId.of(user.id().value()));
    }

    @Override
    public java.util.Map<UserId, Nickname> nicknames(java.util.Collection<UserId> ids) {
        var found = userRepository.findAllById(ids.stream()
                .map(id -> new com.jeeklee.loft.identity.domain.model.user.UserId(id.toString()))
                .toList());
        java.util.Map<UserId, Nickname> result = new java.util.HashMap<>();
        found.forEach(user -> user.nicknameIfSet()
                .ifPresent(n -> result.put(
                        UserId.of(user.id().value()),
                        new Nickname(n.name().value(), n.tag().value()))));
        return result;
    }

    @Override
    public Optional<UserId> resolve(@Nullable UserId id, @Nullable String handle) {
        if (id != null)
            return userLookupDao
                    .onboardedId(new com.jeeklee.loft.identity.domain.model.user.UserId(id.toString()))
                    .map(found -> UserId.of(found.value()));
        String[] parts = java.util.Objects.requireNonNull(handle).split("#", -1);
        if (parts.length != 2) throw new InvalidHandle();
        String name, tag;
        try {
            name = NicknameName.of(parts[0]).value();
            tag = NicknameTag.parse(parts[1]).value();
        } catch (AbstractException | IllegalArgumentException e) {
            throw new InvalidHandle();
        }
        return userLookupDao.exactOnboardedId(name, tag).map(found -> UserId.of(found.value()));
    }

    private Member member(User u) {
        var n = u.nicknameIfSet().orElseThrow();
        var a = avatarService.resolve(u.avatarIfSet().orElseThrow());
        return new Member(
                u.id().value(),
                n.name().value(),
                n.tag().value(),
                new Avatar(a.skin(), a.hairStyle(), a.hairColor(), a.outfit(), a.accessory()));
    }
}
