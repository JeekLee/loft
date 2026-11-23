package com.jeeklee.loft.gathering.application.dao;

import com.jeeklee.loft.gathering.domain.model.gathering.StudioGathering;

import java.time.Instant;
import java.util.*;

public interface GatheringDao {
    Optional<StudioGathering> find(String id);

    List<StudioGathering> venue(String key);

    List<StudioGathering> visible(Instant now);

    List<StudioGathering> visibleForVenue(String key, Instant now);
}
