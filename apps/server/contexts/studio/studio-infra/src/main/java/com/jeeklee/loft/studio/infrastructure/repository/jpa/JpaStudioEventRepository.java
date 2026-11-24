package com.jeeklee.loft.studio.infrastructure.repository.jpa;

import com.jeeklee.loft.studio.infrastructure.entity.StudioEventJpaEntity;
import java.time.Instant;
import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface JpaStudioEventRepository extends JpaRepository<StudioEventJpaEntity, String> {
    List<StudioEventJpaEntity> findByStudioId(String key);

    Optional<StudioEventJpaEntity> findByCreatedByAndClientId(UUID actor, UUID client);

    @Query(value = "select distinct studio_id from loft.studio_event where owner_id=:owner", nativeQuery = true)
    List<String> ownerVenues(UUID owner);

    @Query(
            value =
                    "select * from loft.studio_event where cancelled_at is null and effective_ends_at>:now and starts_at<:horizon",
            nativeQuery = true)
    List<StudioEventJpaEntity> visible(Instant now, Instant horizon);

    @Query(
            value =
                    "select * from loft.studio_event where studio_id=:key and cancelled_at is null and effective_ends_at>:now and starts_at<:horizon order by starts_at",
            nativeQuery = true)
    List<StudioEventJpaEntity> visibleForVenue(String key, Instant now, Instant horizon);

    @Modifying
    @Query(
            value =
                    "delete from loft.studio_event where id in (:ids) and coalesce(cancelled_at,effective_ends_at)<:cutoff",
            nativeQuery = true)
    int purge(Instant cutoff, Collection<String> ids);
}
