package com.jeeklee.loft.world.infrastructure.external.identity;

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

    private final com.jeeklee.loft.identity.api.internal.WorldProfiles worldProfiles;

    @Override
    public Optional<Profile> find(ParticipantId participant) {
        return worldProfiles
                .find(participant.value())
                .map(p -> new Profile(
                        p.name(),
                        p.tag(),
                        new Appearance(p.skin(), p.hairStyle(), p.hairColor(), p.outfit(), p.accessory())));
    }
}
