package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.util.Optional;

/** Resolves the caller's current allocation through studio's application layer, off the actor thread. */
public interface OwnStudios {
    Optional<String> allocatedTo(ParticipantId owner);
}
