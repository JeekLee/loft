package com.jeeklee.loft.moderation.infrastructure.repository.jpa;

import com.jeeklee.loft.moderation.infrastructure.entity.ReportJpaEntity;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JpaReportRepository extends JpaRepository<ReportJpaEntity, UUID> {

    @Query("select r from ReportJpaEntity r order by r.createdAt desc, r.id desc")
    List<ReportJpaEntity> findNewest(Limit limit);

    @Query("select r from ReportJpaEntity r where r.createdAt < :at or (r.createdAt = :at and r.id < :id)"
            + " order by r.createdAt desc, r.id desc")
    List<ReportJpaEntity> findNewestAfter(@Param("at") Instant at, @Param("id") UUID id, Limit limit);
}
