package com.jeeklee.loft.notification.infrastructure.external.identity;

import com.jeeklee.loft.identity.api.internal.MemberDirectory;
import com.jeeklee.loft.notification.application.port.NotificationMembers;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class IdentityNotificationMembers implements NotificationMembers {
    private final MemberDirectory memberDirectory;

    @Override
    public Map<UUID, Member> findAll(Set<UUID> ids) {
        Map<UUID, Member> result = new HashMap<>();
        if (ids.isEmpty()) return result;
        for (var u : memberDirectory.findAllById(
                ids.stream().map(id -> id.toString()).toList()))
            u.nicknameIfSet().ifPresent(n -> result.put(UUID.fromString(u.id()), new Member(n.name(), n.tag())));
        return result;
    }
}
