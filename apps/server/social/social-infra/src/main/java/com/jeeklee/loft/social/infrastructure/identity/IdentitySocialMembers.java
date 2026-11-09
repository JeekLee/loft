package com.jeeklee.loft.social.infrastructure.identity;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.application.service.AvatarService;
import com.jeeklee.loft.identity.domain.model.*;
import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.social.application.port.SocialMembers;
import com.jeeklee.loft.social.domain.exception.SocialErrorCode;
import com.jeeklee.loft.social.domain.model.UserId;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
class IdentitySocialMembers implements SocialMembers {
    private final UserRepository users;
    private final AvatarService avatars;

    IdentitySocialMembers(UserRepository users, AvatarService avatars) {
        this.users = users;
        this.avatars = avatars;
    }

    public Optional<Member> find(UserId id) {
        return users.findById(new com.jeeklee.loft.identity.domain.model.UserId(id.toString()))
                .filter(User::onboarded)
                .map(this::member);
    }

    public Optional<Member> exact(String handle) {
        String[] parts = handle.split("#", -1);
        if (parts.length != 2) throw ExceptionCreator.create(SocialErrorCode.INVALID_HANDLE);
        String name, tag;
        try {
            name = NicknameName.of(parts[0]).value();
            tag = NicknameTag.parse(parts[1]).value();
        } catch (AbstractException | IllegalArgumentException e) {
            throw ExceptionCreator.create(SocialErrorCode.INVALID_HANDLE);
        }
        return users.findExactNickname(name, tag).filter(User::onboarded).map(this::member);
    }

    private Member member(User u) {
        var n = u.nickname().orElseThrow();
        var a = avatars.resolve(u.avatar().orElseThrow());
        return new Member(
                u.id().value(),
                n.name().value(),
                n.tag().value(),
                new Avatar(a.skin(), a.hairStyle(), a.hairColor(), a.outfit(), a.accessory()));
    }
}
