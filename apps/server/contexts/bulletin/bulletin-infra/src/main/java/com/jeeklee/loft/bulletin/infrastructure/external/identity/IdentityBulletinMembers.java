package com.jeeklee.loft.bulletin.infrastructure.external.identity;

import com.jeeklee.loft.bulletin.application.port.BulletinMembers;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.identity.api.internal.MemberDirectory;
import com.jeeklee.loft.identity.api.internal.MemberDirectory.MemberData;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class IdentityBulletinMembers implements BulletinMembers {
    private final MemberDirectory memberDirectory;

    @Override
    public boolean isAdmin(AuthorId user) {
        return memberDirectory
                .findById(user.value())
                .map(u -> "ADMIN".equals(u.role()))
                .orElse(false);
    }

    @Override
    public Map<AuthorId, Author> authors(Collection<AuthorId> ids) {
        Map<AuthorId, Author> result = new HashMap<>();
        for (MemberData user :
                memberDirectory.findAllById(ids.stream().map(id -> id.value()).toList())) {
            user.nicknameIfSet().ifPresent(n -> result.put(new AuthorId(user.id()), new Author(n.name(), n.tag())));
        }
        return result;
    }
}
