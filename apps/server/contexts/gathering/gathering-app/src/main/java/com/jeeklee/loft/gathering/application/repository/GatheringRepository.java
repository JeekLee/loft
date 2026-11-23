package com.jeeklee.loft.gathering.application.repository;

import com.jeeklee.loft.gathering.domain.model.gathering.StudioGathering;

import java.time.*;
import java.util.*;

public interface GatheringRepository {
    void lock(String venueKey);

    Optional<StudioGathering> find(String id);

    Optional<StudioGathering> byClient(UUID actor, UUID clientId);

    List<StudioGathering> venue(String key);

    List<String> ownerVenues(UUID owner);

    StudioGathering save(StudioGathering gathering);

    int purge(Instant cutoff, int limit);
}
