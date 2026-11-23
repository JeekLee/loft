package com.jeeklee.loft.message.infrastructure.identity;

import com.jeeklee.loft.identity.domain.model.user.NicknameName;
import com.jeeklee.loft.identity.domain.model.user.NicknameTag;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;

import com.jeeklee.loft.identity.application.dao.UserLookupDao;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.message.application.port.MessageMembers;
import com.jeeklee.loft.message.domain.exception.MessageErrorCode;
import com.jeeklee.loft.shared.exception.*;
import java.util.*;
import org.springframework.stereotype.Component;

/** Identity's onboarded accounts; handles resolve exactly like social's friend requests (identity's normalisation). */
@Component
class IdentityMessageMembers implements MessageMembers {
    private final UserRepository users;
    private final UserLookupDao lookup;

    IdentityMessageMembers(UserRepository users, UserLookupDao lookup) {
        this.users = users;
        this.lookup = lookup;
    }

    @Override
    public Optional<Member> find(com.jeeklee.loft.message.domain.model.common.UserId user) {
        return users.findById(new UserId(user.toString()))
                .filter(User::onboarded)
                .flatMap(User::nickname)
                .map(n -> new Member(n.name().value(), n.tag().value()));
    }

    @Override
    public Optional<com.jeeklee.loft.message.domain.model.common.UserId> findByHandle(String handle) {
        String[] parts = handle.split("#", -1);
        if (parts.length != 2) throw ExceptionCreator.create(MessageErrorCode.INVALID_REQUEST);
        String name, tag;
        try {
            name = NicknameName.of(parts[0]).value();
            tag = NicknameTag.parse(parts[1]).value();
        } catch (AbstractException | IllegalArgumentException e) {
            throw ExceptionCreator.create(MessageErrorCode.INVALID_REQUEST);
        }
        return lookup.exactOnboardedId(name, tag)
                .map(found -> new com.jeeklee.loft.message.domain.model.common.UserId(UUID.fromString(found.value())));
    }
}
