package com.jeeklee.loft.studio.infrastructure.persistence;

import java.time.Instant;
import java.util.*;
import org.springframework.data.jpa.repository.*;

interface JpaStudioAnnouncementRepository extends JpaRepository<StudioAnnouncementJpaEntity, UUID> {
    List<StudioAnnouncementJpaEntity> findByStudioId(String studioId);

    @Modifying
    @Query("delete from StudioAnnouncementJpaEntity a where a.studioId=:studioId")
    int deleteForStudio(String studioId);

    @Query(
            "select distinct a.studioId from StudioAnnouncementJpaEntity a where coalesce(a.takenDownAt,a.endsAt) < :cutoff order by a.studioId")
    List<String> studiosWithExpiredBefore(Instant cutoff);

    @Modifying
    @Query(
            "delete from StudioAnnouncementJpaEntity a where a.studioId=:studioId and coalesce(a.takenDownAt,a.endsAt) < :cutoff")
    int purgeEndedBefore(String studioId, Instant cutoff);
}
