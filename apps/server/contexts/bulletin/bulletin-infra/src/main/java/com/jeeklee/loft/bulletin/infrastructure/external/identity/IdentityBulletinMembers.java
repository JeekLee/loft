package com.jeeklee.loft.bulletin.infrastructure.external.identity;

import com.jeeklee.loft.bulletin.application.port.BulletinMembers;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.identity.application.dto.UserData;
import com.jeeklee.loft.identity.application.service.UserQueries;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class IdentityBulletinMembers implements BulletinMembers {
    private final UserQueries userQueries;

    @Override
    public boolean isAdmin(AuthorId user) {
        return userQueries
                .findById(user.value())
                .map(u -> "ADMIN".equals(u.role()))
                .orElse(false);
    }

    @Override
    public Map<AuthorId, Author> authors(Collection<AuthorId> ids) {
        Map<AuthorId, Author> result = new HashMap<>();
        for (UserData user :
                userQueries.findAllById(ids.stream().map(id -> id.value()).toList())) {
            user.nicknameIfSet().ifPresent(n -> result.put(new AuthorId(user.id()), new Author(n.name(), n.tag())));
        }
        return result;
    }
}
