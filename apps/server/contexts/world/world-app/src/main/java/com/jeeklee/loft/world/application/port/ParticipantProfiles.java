package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.Profile;
import java.util.Optional;

/**
 * How a participant looks to others (name, tag, avatar), read from identity when someone joins or changes their
 * nickname or avatar. Implemented in {@code world-infra} against identity's application layer. Blocking (a database
 * read): never call it on the actor thread; the realtime adapter resolves the profile and puts it in the command.
 */
public interface ParticipantProfiles {

    /** The current profile, or empty when the account is gone or not onboarded. */
    Optional<Profile> find(ParticipantId participant);

    default Optional<String> displayName(String participant) {
        ParticipantId id;
        try {
            id = new ParticipantId(participant);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        return find(id).map(Profile::displayName);
    }
}
