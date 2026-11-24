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
import org.springframework.stereotype.Component;

@Component
class IdentityBulletinMembers implements BulletinMembers {
    private final UserRepository users;

    IdentityBulletinMembers(UserRepository users) {
        this.users = users;
    }

    @Override
    public boolean isAdmin(AuthorId user) {
        return users.findById(new UserId(user.value()))
                .map(u -> u.role() == Role.ADMIN)
                .orElse(false);
    }

    @Override
    public Map<AuthorId, Author> authors(Collection<AuthorId> ids) {
        Map<AuthorId, Author> result = new HashMap<>();
        for (User user :
                users.findAllById(ids.stream().map(id -> new UserId(id.value())).toList())) {
            user.nickname()
                    .ifPresent(n -> result.put(
                            new AuthorId(user.id().value()),
                            new Author(n.name().value(), n.tag().value())));
        }
        return result;
    }
}
