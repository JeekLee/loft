package com.jeeklee.loft.gathering.infrastructure.identity;

import com.jeeklee.loft.identity.domain.model.user.Role;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;

import com.jeeklee.loft.gathering.application.port.GatheringMembers;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
class IdentityGatheringMembers implements GatheringMembers {
    private final UserRepository users;

    IdentityGatheringMembers(UserRepository users) {
        this.users = users;
    }

    @Override
    public boolean isAdmin(UUID user) {
        return users.findById(new UserId(user.toString()))
                .map(u -> u.role() == Role.ADMIN)
                .orElse(false);
    }

    @Override
    public boolean exists(UUID user) {
        return users.findById(new UserId(user.toString()))
                .filter(User::onboarded)
                .isPresent();
    }
}
