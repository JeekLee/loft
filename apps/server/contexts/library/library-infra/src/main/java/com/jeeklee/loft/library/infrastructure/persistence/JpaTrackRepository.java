package com.jeeklee.loft.library.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface JpaTrackRepository extends JpaRepository<TrackJpaEntity, UUID> {

    @Query("select u from TrackJpaEntity u where u.ownerId = :owner order by u.createdAt desc, u.id desc")
    List<TrackJpaEntity> findByOwnerNewestFirst(@Param("owner") UUID owner);

    @Query("select coalesce(sum(u.sizeBytes + u.coverBytes), 0) from TrackJpaEntity u where u.ownerId = :owner")
    long sumStoredBytes(@Param("owner") UUID owner);
}
