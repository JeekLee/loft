package com.jeeklee.loft.studio.application.dao;

import com.jeeklee.loft.studio.domain.model.event.StudioEvent;
import java.time.Instant;
import java.util.*;

public interface StudioEventDao {
    Optional<StudioEvent> find(String id);

    List<StudioEvent> venue(String key);

    List<StudioEvent> visible(Instant now);

    List<StudioEvent> visibleForVenue(String key, Instant now);
}
