package com.jeeklee.loft.library.infrastructure.repository.jpa;

import com.jeeklee.loft.library.infrastructure.entity.UploadTrackJpaEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JpaTrackRepository extends JpaRepository<UploadTrackJpaEntity, UUID> {

    @Query("select u from UploadTrackJpaEntity u where u.ownerId = :owner order by u.createdAt desc, u.id desc")
    List<UploadTrackJpaEntity> findByOwnerNewestFirst(@Param("owner") UUID owner);

    @Query("select coalesce(sum(u.sizeBytes + u.coverBytes), 0) from UploadTrackJpaEntity u where u.ownerId = :owner")
    long sumStoredBytes(@Param("owner") UUID owner);
}
