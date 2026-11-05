package com.jeeklee.loft.playback.infrastructure.identity;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.Role;
import com.jeeklee.loft.playback.application.port.HallSeedAdmin;
import com.jeeklee.loft.playback.application.service.Actor;
import com.jeeklee.loft.playback.domain.model.MemberId;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Selects only the configured bootstrap email and rechecks its stored role; never grants admin. */
@Component
class IdentityHallSeedAdmin implements HallSeedAdmin {
    private final UserRepository users;
    private final String email;

    IdentityHallSeedAdmin(UserRepository users, @Value("${loft.identity.admin-bootstrap.email:}") String email) {
        this.users = users;
        this.email = email.trim();
    }

    @Override
    public Optional<Actor> find() {
        if (email.isEmpty()) return Optional.empty();
        return users.findByEmail(email)
                .filter(user -> user.role() == Role.ADMIN)
                .map(user -> new Actor(
                        new MemberId(user.id().value()),
                        user.nickname().map(n -> n.name().value()).orElse("관리자"),
                        true));
    }
}
