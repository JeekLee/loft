package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.application.dto.AudienceSpace;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import java.util.Optional;
import java.util.Set;

/**
 * Who is in each {@link AudienceSpace} (M5 P6: playback's audience), read from the immutable copy the world actor
 * publishes after every command that moved someone between spaces or changed their connection. The copy is published
 * <b>before</b> that command's replies reach the {@link WorldOutbox} (plan "모델 결정", Ruling R3): whoever reads it
 * after seeing a StudioEntered, Snapshot, FloorChanged or StudioExited already sees the move. Safe from any thread;
 * never blocks.
 */
public interface AudienceDirectory {

    /** The space {@code participant} is in (grace included), empty outside every space or out of the world. */
    Optional<AudienceSpace> spaceOf(ParticipantId participant);

    /** Everyone in {@code space}, disconnect grace included. */
    Set<ParticipantId> members(AudienceSpace space);

    /** The floor the hall is ({@code Scope.floor_id} of hall music): the hall map's id, the one source of it. */
    FloorId hallFloor();

    /** The live connections of the people in {@code space} (someone in the grace has none). */
    Set<ConnectionId> connections(AudienceSpace space);

    default Optional<AudienceSpace> spaceOfId(String participant) {
        return spaceOf(new ParticipantId(participant));
    }
}
