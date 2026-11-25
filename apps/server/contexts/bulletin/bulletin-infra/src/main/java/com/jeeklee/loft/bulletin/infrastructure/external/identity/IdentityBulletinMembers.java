package com.jeeklee.loft.bulletin.infrastructure.external.identity;

import com.jeeklee.loft.bulletin.application.port.BulletinMembers;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.user.Role;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class IdentityBulletinMembers implements BulletinMembers {
    private final UserRepository userRepository;

    @Override
    public boolean isAdmin(AuthorId user) {
        return userRepository
                .findById(new UserId(user.value()))
                .map(u -> u.role() == Role.ADMIN)
                .orElse(false);
    }

    @Override
    public Map<AuthorId, Author> authors(Collection<AuthorId> ids) {
        Map<AuthorId, Author> result = new HashMap<>();
        for (User user : userRepository.findAllById(
                ids.stream().map(id -> new UserId(id.value())).toList())) {
            user.nicknameIfSet()
                    .ifPresent(n -> result.put(
                            new AuthorId(user.id().value()),
                            new Author(n.name().value(), n.tag().value())));
        }
        return result;
    }
}
