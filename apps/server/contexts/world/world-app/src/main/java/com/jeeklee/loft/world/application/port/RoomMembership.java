package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.application.dto.RoomId;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.util.Optional;

/**
 * Which room someone is in, read from the world actor's own state (planner contract). M3 has no rooms yet, so the
 * actor's answer is always empty ({@link #NONE}); M4 answers from studio entry.
 */
@FunctionalInterface
public interface RoomMembership {

    RoomMembership NONE = participant -> Optional.empty();

    Optional<RoomId> roomOf(ParticipantId participant);
}
