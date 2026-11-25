package com.jeeklee.loft.world.infrastructure.external.identity;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.application.service.AvatarService;
import com.jeeklee.loft.identity.domain.model.user.AvatarAppearance;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.world.application.port.ParticipantProfiles;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.Appearance;
import com.jeeklee.loft.world.domain.model.presence.Profile;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * {@link ParticipantProfiles} from identity (CONTEXT_MAP {@code world → identity}): the onboarded user's nickname name
 * and tag, and their stored avatar look resolved against the current manifest (an id the manifest dropped shows as
 * that axis' default, ruling R11).
 */
@Component
@RequiredArgsConstructor
public class IdentityParticipantProfiles implements ParticipantProfiles {

    private final UserRepository userRepository;
    private final AvatarService avatarService;

    @Override
    public Optional<Profile> find(ParticipantId participant) {
        return userRepository.findById(new UserId(participant.value())).flatMap(this::profile);
    }

    /** The world's view of an avatar look (identity's type never crosses into the world model). */
    private Appearance appearance(AvatarAppearance look) {
        AvatarAppearance resolved = avatarService.resolve(look);
        return new Appearance(
                resolved.skin(), resolved.hairStyle(), resolved.hairColor(), resolved.outfit(), resolved.accessory());
    }

    private Optional<Profile> profile(User user) {
        if (user.nicknameIfSet().isEmpty() || user.avatarIfSet().isEmpty()) {
            return Optional.empty(); // not onboarded: never in the world (the /ws gate requires both steps)
        }
        return Optional.of(new Profile(
                user.nicknameIfSet().get().name().value(),
                user.nicknameIfSet().get().tag().value(),
                appearance(user.avatarIfSet().get())));
    }
}
