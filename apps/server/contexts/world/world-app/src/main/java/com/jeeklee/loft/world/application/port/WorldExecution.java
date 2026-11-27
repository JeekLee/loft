package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.application.dto.WorldCommand;

/** App-owned execution port. Implemented by the infrastructure host; never exposed to inbound adapters. */
public interface WorldExecution {
    void tell(WorldCommand command);

    boolean offer(WorldCommand command);

    AudienceDirectory audience();

    OccupancyFeed occupancy();

    RoomMembership roomMembership();

    String worldId();
}
