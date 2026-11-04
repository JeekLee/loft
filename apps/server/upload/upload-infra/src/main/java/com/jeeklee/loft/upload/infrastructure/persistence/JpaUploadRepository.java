package com.jeeklee.loft.upload.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface JpaUploadRepository extends JpaRepository<UploadJpaEntity, UUID> {

    @Query("select u from UploadJpaEntity u where u.ownerId = :owner order by u.createdAt desc, u.id desc")
    List<UploadJpaEntity> findByOwnerNewestFirst(@Param("owner") UUID owner);

    @Query("select coalesce(sum(u.sizeBytes + u.coverBytes), 0) from UploadJpaEntity u where u.ownerId = :owner")
    long sumStoredBytes(@Param("owner") UUID owner);
}
