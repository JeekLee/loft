package com.jeeklee.loft.studio.infrastructure.repository;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.shared.lock.LockNamespace;
import com.jeeklee.loft.shared.setting.database.lock.PgAdvisoryLocks;
import com.jeeklee.loft.studio.application.repository.StudioEventRepository;
import com.jeeklee.loft.studio.domain.exception.StudioEventErrorCode;
import com.jeeklee.loft.studio.domain.model.event.StudioEvent;
import com.jeeklee.loft.studio.infrastructure.mapper.StudioEventEntityMapper;
import com.jeeklee.loft.studio.infrastructure.repository.jpa.JpaStudioEventRepository;
import jakarta.persistence.EntityManager;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
class StudioEventRepositoryImpl implements StudioEventRepository {
    private final JpaStudioEventRepository jpa;
    private final PgAdvisoryLocks locks;
    private final EntityManager em;

    StudioEventRepositoryImpl(JpaStudioEventRepository jpa, EntityManager em, PgAdvisoryLocks locks) {
        this.locks = locks;
        this.jpa = jpa;
        this.em = em;
    }

    @Override
    public void lock(String key) {
        locks.lock(LockNamespace.STUDIO_EVENT, key);
        em.clear();
    }

    @Override
    public Optional<StudioEvent> find(String id) {
        return jpa.findById(id).map(StudioEventEntityMapper::toDomain);
    }

    @Override
    public Optional<StudioEvent> byClient(UUID actor, UUID client) {
        return jpa.findByCreatedByAndClientId(actor, client).map(StudioEventEntityMapper::toDomain);
    }

    @Override
    public List<StudioEvent> venue(String key) {
        return jpa.findByStudioId(key).stream()
                .map(StudioEventEntityMapper::toDomain)
                .toList();
    }

    @Override
    public List<String> ownerVenues(UUID owner) {
        return jpa.ownerVenues(owner);
    }

    @Override
    public StudioEvent save(StudioEvent g) {
        try {
            return StudioEventEntityMapper.toDomain(jpa.saveAndFlush(StudioEventEntityMapper.toEntity(g)));
        } catch (RuntimeException e) {
            for (Throwable cause = e; cause != null; cause = cause.getCause())
                if (cause instanceof SQLException sql && "23P01".equals(sql.getSQLState()))
                    throw ExceptionCreator.create(StudioEventErrorCode.OVERLAP, e);
            throw e;
        }
    }

    @Override
    public int purge(Instant cutoff, int limit) {
        @SuppressWarnings("unchecked")
        List<Object[]> candidates = em.createNativeQuery(
                        "select id,studio_id from loft.studio_event where coalesce(cancelled_at,effective_ends_at)<:cutoff order by coalesce(cancelled_at,effective_ends_at),id limit :limit",
                        Object[].class)
                .setParameter("cutoff", cutoff)
                .setParameter("limit", Math.min(limit, 500))
                .getResultList();
        if (candidates.isEmpty()) return 0;
        candidates.stream().map(row -> (String) row[1]).distinct().sorted().forEach(this::lock);
        return jpa.purge(cutoff, candidates.stream().map(row -> (String) row[0]).toList());
    }
}
