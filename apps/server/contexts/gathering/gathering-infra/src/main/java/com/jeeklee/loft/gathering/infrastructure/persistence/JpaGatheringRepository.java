package com.jeeklee.loft.gathering.infrastructure.persistence;

import java.time.Instant;
import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface JpaGatheringRepository extends JpaRepository<GatheringJpaEntity, String> {
    List<GatheringJpaEntity> findByStudioId(String key);

    Optional<GatheringJpaEntity> findByCreatedByAndClientId(UUID actor, UUID client);

    @Query(value = "select distinct studio_id from loft.gathering where owner_id=:owner", nativeQuery = true)
    List<String> ownerVenues(UUID owner);

    @Query(
            value =
                    "select * from loft.gathering where cancelled_at is null and effective_ends_at>:now and starts_at<:horizon",
            nativeQuery = true)
    List<GatheringJpaEntity> visible(Instant now, Instant horizon);

    @Query(
            value =
                    "select * from loft.gathering where studio_id=:key and cancelled_at is null and effective_ends_at>:now and starts_at<:horizon order by starts_at",
            nativeQuery = true)
    List<GatheringJpaEntity> visibleForVenue(String key, Instant now, Instant horizon);

    @Modifying
    @Query(
            value =
                    "delete from loft.gathering where id in (:ids) and coalesce(cancelled_at,effective_ends_at)<:cutoff",
            nativeQuery = true)
    int purge(Instant cutoff, Collection<String> ids);
}
