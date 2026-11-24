package com.jeeklee.loft.voice.infrastructure.external.world;

import com.jeeklee.loft.voice.application.port.VoiceDirectory;
import com.jeeklee.loft.world.application.actor.WorldSettings;
import com.jeeklee.loft.world.application.port.ParticipantProfiles;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.Profile;
import java.util.Optional;

/**
 * Voice's view of the world through world's application layer (CONTEXT_MAP: voice → world; voice → identity is not
 * allowed, so the nickname comes from world's {@link ParticipantProfiles}, which world implements over identity).
 * The world id is the one the world actor runs with ({@code WorldSettings.defaults()}, "loft", R2).
 *
 * <p>Keep in step with {@code com.jeeklee.loft.api.realtime.WorldRuntime}, which builds the actor's settings from
 * {@code WorldSettings.defaults().worldId()} too. If the world id ever becomes configurable there, expose it through a
 * world-app port and read it here, or voice would join a different room than the world (review V4 M3).
 */
public class WorldVoiceDirectory implements VoiceDirectory {

    private final ParticipantProfiles profiles;
    private final String worldId;

    public WorldVoiceDirectory(ParticipantProfiles profiles) {
        this(profiles, WorldSettings.defaults().worldId());
    }

    WorldVoiceDirectory(ParticipantProfiles profiles, String worldId) {
        this.profiles = profiles;
        this.worldId = worldId;
    }

    @Override
    public String worldId() {
        return worldId;
    }

    @Override
    public Optional<String> displayName(String userId) {
        ParticipantId participant;
        try {
            participant = new ParticipantId(userId);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        return profiles.find(participant).map(Profile::displayName);
    }
}
