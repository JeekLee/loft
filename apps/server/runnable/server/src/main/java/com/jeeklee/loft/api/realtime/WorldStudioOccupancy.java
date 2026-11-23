package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.notification.application.port.StudioOccupancy;
import com.jeeklee.loft.world.application.port.RoomId;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * M22 R17c: whether someone is inside a studio room right now, from the room membership copy the world actor
 * publishes after every change (disconnect grace included). Safe from any thread; never asks the actor.
 */
@Component
public class WorldStudioOccupancy implements StudioOccupancy {
    private final WorldRuntime world;

    public WorldStudioOccupancy(WorldRuntime world) {
        this.world = world;
    }

    @Override
    public boolean inside(UUID user, String studioId) {
        return world.roomMembership()
                .roomOf(new ParticipantId(user.toString()))
                .map(RoomId::studioId)
                .filter(studioId::equals)
                .isPresent();
    }
}
