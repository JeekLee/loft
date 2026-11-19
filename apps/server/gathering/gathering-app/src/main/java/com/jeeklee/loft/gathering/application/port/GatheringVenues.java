package com.jeeklee.loft.gathering.application.port;

import java.util.*;
import org.jspecify.annotations.Nullable;

public interface GatheringVenues {
    record Studio(
            String id,
            String kind,
            int floor,
            int slot,
            String name,
            @Nullable UUID ownerId,
            boolean active) {}

    Optional<Studio> owned(UUID owner);

    Optional<Studio> recorded(String id);
}
