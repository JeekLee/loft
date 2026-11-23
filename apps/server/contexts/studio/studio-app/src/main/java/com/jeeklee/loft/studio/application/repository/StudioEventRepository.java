package com.jeeklee.loft.studio.application.repository;

import com.jeeklee.loft.studio.domain.model.event.StudioEvent;
import java.time.*;
import java.util.*;

public interface StudioEventRepository {
    void lock(String venueKey);

    Optional<StudioEvent> find(String id);

    Optional<StudioEvent> byClient(UUID actor, UUID clientId);

    List<StudioEvent> venue(String key);

    List<String> ownerVenues(UUID owner);

    StudioEvent save(StudioEvent gathering);

    int purge(Instant cutoff, int limit);
}
