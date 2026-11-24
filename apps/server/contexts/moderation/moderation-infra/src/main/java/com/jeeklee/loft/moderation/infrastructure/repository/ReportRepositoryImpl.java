package com.jeeklee.loft.moderation.infrastructure.repository;

import com.jeeklee.loft.moderation.application.dao.ReportCursor;
import com.jeeklee.loft.moderation.application.dao.ReportDao;
import com.jeeklee.loft.moderation.application.repository.ReportRepository;
import com.jeeklee.loft.moderation.domain.model.report.Report;
import com.jeeklee.loft.moderation.infrastructure.entity.ReportJpaEntity;
import com.jeeklee.loft.moderation.infrastructure.mapper.ReportEntityMapper;
import com.jeeklee.loft.moderation.infrastructure.repository.jpa.JpaReportRepository;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Repository;

/** JPA adapter for {@link ReportRepository} and {@link ReportDao} over {@code loft.reports}. */
@Repository
class ReportRepositoryImpl implements ReportRepository, ReportDao {

    private final JpaReportRepository jpa;
    private final EntityManager entityManager;

    ReportRepositoryImpl(JpaReportRepository jpa, EntityManager entityManager) {
        this.jpa = jpa;
        this.entityManager = entityManager;
    }

    @Override
    public void add(Report report) {
        entityManager.persist(ReportEntityMapper.toEntity(report));
        entityManager.flush();
    }

    /** Keyset page on (created_at desc, id desc) — index {@code reports_newest_idx}. */
    @Override
    public List<Report> newestFirst(@Nullable ReportCursor after, int limit) {
        List<ReportJpaEntity> rows = after == null
                ? jpa.findNewest(Limit.of(limit))
                : jpa.findNewestAfter(after.createdAt(), after.id().uuid(), Limit.of(limit));
        return rows.stream().map(ReportEntityMapper::toDomain).toList();
    }
}
