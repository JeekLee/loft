package com.jeeklee.loft.studio.infrastructure.repository.jpa;

import com.jeeklee.loft.studio.infrastructure.entity.StudioAnnouncementJpaEntity;
import java.time.Instant;
import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface JpaStudioAnnouncementRepository extends JpaRepository<StudioAnnouncementJpaEntity, UUID> {
    List<StudioAnnouncementJpaEntity> findByStudioId(String studioId);

    @Modifying
    @Query("delete from StudioAnnouncementJpaEntity a where a.studioId=:studioId")
    int deleteForStudio(String studioId);

    @Modifying
    @Query(value = """
            delete from loft.studio_announcement a
            where coalesce(a.taken_down_at,a.ends_at) < :cutoff
              and a.id in (
                select id from loft.studio_announcement
                where coalesce(taken_down_at,ends_at) < :cutoff
                order by id limit :batchSize
              )
            """, nativeQuery = true)
    int purgeEndedBefore(Instant cutoff, int batchSize);
}
