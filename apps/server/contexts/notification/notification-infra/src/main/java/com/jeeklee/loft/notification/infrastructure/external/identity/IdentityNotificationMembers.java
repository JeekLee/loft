package com.jeeklee.loft.notification.infrastructure.external.identity;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.notification.application.port.NotificationMembers;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
class IdentityNotificationMembers implements NotificationMembers {
    private final UserRepository users;

    IdentityNotificationMembers(UserRepository users) {
        this.users = users;
    }

    @Override
    public Map<UUID, Member> findAll(Set<UUID> ids) {
        Map<UUID, Member> result = new HashMap<>();
        if (ids.isEmpty()) return result;
        for (var u : users.findAllById(
                ids.stream().map(id -> new UserId(id.toString())).toList()))
            u.nickname()
                    .ifPresent(n -> result.put(
                            UUID.fromString(u.id().value()),
                            new Member(n.name().value(), n.tag().value())));
        return result;
    }
}
