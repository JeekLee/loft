package com.jeeklee.loft.notification.infrastructure.external.identity;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.notification.application.port.NotificationMembers;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class IdentityNotificationMembers implements NotificationMembers {
    private final UserRepository userRepository;

    @Override
    public Map<UUID, Member> findAll(Set<UUID> ids) {
        Map<UUID, Member> result = new HashMap<>();
        if (ids.isEmpty()) return result;
        for (var u : userRepository.findAllById(
                ids.stream().map(id -> new UserId(id.toString())).toList()))
            u.nicknameIfSet()
                    .ifPresent(n -> result.put(
                            UUID.fromString(u.id().value()),
                            new Member(n.name().value(), n.tag().value())));
        return result;
    }
}
