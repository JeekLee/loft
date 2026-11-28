package com.jeeklee.loft.notification.infrastructure.external.world;

import com.jeeklee.loft.notification.application.port.StudioOccupancy;
import com.jeeklee.loft.world.api.internal.WorldAccess;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * M22 R17c: whether someone is inside a studio room right now, from the room membership copy the world actor
 * publishes after every change (disconnect grace included). Safe from any thread; never asks the actor.
 */
@Component
@RequiredArgsConstructor
public class WorldStudioOccupancy implements StudioOccupancy {
    private final WorldAccess worldAccess;

    @Override
    public boolean inside(UUID user, String studioId) {
        return worldAccess.roomOf(user.toString()).filter(studioId::equals).isPresent();
    }
}
