package com.jeeklee.loft.identity.api.internal;

import com.jeeklee.loft.identity.application.service.AvatarService;
import com.jeeklee.loft.identity.application.service.UserQueries;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class WorldProfilesAdapter implements WorldProfiles {
    private final UserQueries userQueries;
    private final AvatarService avatarService;

    @Override
    public Optional<Profile> find(String id) {
        return userQueries.findById(id).flatMap(user -> {
            if (user.nicknameIfSet().isEmpty() || user.avatarIfSet().isEmpty()) return Optional.empty();
            var name = user.nicknameIfSet().orElseThrow();
            var look = avatarService.resolveAvatar(user.avatarIfSet().orElseThrow());
            return Optional.of(new Profile(
                    name.name(),
                    name.tag(),
                    look.skin(),
                    look.hairStyle(),
                    look.hairColor(),
                    look.outfit(),
                    look.accessory()));
        });
    }
}
