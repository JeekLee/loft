package com.jeeklee.loft.studio.application.repository;

import com.jeeklee.loft.studio.domain.model.announcement.StudioAnnouncement;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;

import java.time.Instant;
import java.util.List;

public interface StudioAnnouncementRepository {
    List<StudioAnnouncement> findByStudio(StudioId studio);

    StudioAnnouncement save(StudioAnnouncement item);

    int deleteByStudio(StudioId studio);

    /** At most batchSize already-invisible rows, with expiry rechecked at deletion; caller supplies a transaction.
     * Does not lock studio rows, change revisions or publish events. */
    int purgeEndedBefore(Instant cutoff, int batchSize);
}
