package com.jeeklee.loft.studio.application.repository;

import com.jeeklee.loft.studio.domain.model.*;
import java.time.Instant;
import java.util.List;

public interface StudioAnnouncementRepository {
    List<StudioAnnouncement> findByStudio(StudioId studio);

    StudioAnnouncement save(StudioAnnouncement item);

    int deleteByStudio(StudioId studio);

    List<StudioId> studiosWithExpiredBefore(Instant cutoff);

    int purgeEndedBefore(StudioId studio, Instant cutoff);
}
